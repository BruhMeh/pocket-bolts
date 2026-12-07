/*
 * JNI entry for RetroAchievements hashes: rcheevos does the hashing; CHD images are read through
 * libchdr (rcheevos itself reads cue/bin, gdi and iso). Sectors follow Flycast's chd.cpp: each
 * track's INDEX 01 sits at the disc position after the pregaps (stored or not), tracks are stored
 * padded to 4 frames, and GD-ROMs (CHGD metadata) place their high-density area at LBA 45000.
 */
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include "rc_hash.h"
#include "rc_consoles.h"
#include "libchdr/chd.h"

typedef struct {
    chd_file* chd;
    uint8_t* hunk;
    int64_t hunknum;
    uint32_t frames_per_hunk, unit_bytes;
    uint32_t chd_frame;    /* CHD frame of INDEX 01 */
    uint32_t lba;          /* disc sector of INDEX 01 */
    uint32_t frames;       /* frames from INDEX 01 to the end of the track */
    uint32_t data_offset;  /* user data inside a frame: 16 MODE1_RAW, 24 MODE2_RAW, 0 cooked */
} chd_track_t;

typedef struct { int track, frames, pad, pregap; char type[32], pgtype[32]; } meta_t;

static int get_meta(chd_file* chd, int idx, meta_t* m) {
    char text[256], sub[32], pgsub[32];
    uint32_t len = 0;
    int postgap = 0;
    memset(m, 0, sizeof(*m));
    if (chd_get_metadata(chd, CDROM_TRACK_METADATA2_TAG, idx, text, sizeof(text), &len, NULL, NULL) == CHDERR_NONE) {
        text[sizeof(text) - 1] = 0;
        return sscanf(text, CDROM_TRACK_METADATA2_FORMAT, &m->track, m->type, sub, &m->frames, &m->pregap, m->pgtype, pgsub, &postgap) >= 4;
    }
    if (chd_get_metadata(chd, CDROM_TRACK_METADATA_TAG, idx, text, sizeof(text), &len, NULL, NULL) == CHDERR_NONE) {
        text[sizeof(text) - 1] = 0;
        return sscanf(text, CDROM_TRACK_METADATA_FORMAT, &m->track, m->type, sub, &m->frames) == 4;
    }
    if (chd_get_metadata(chd, GDROM_TRACK_METADATA_TAG, idx, text, sizeof(text), &len, NULL, NULL) == CHDERR_NONE ||
        chd_get_metadata(chd, GDROM_OLD_METADATA_TAG, idx, text, sizeof(text), &len, NULL, NULL) == CHDERR_NONE) {
        text[sizeof(text) - 1] = 0;
        return sscanf(text, GDROM_TRACK_METADATA_FORMAT, &m->track, m->type, sub, &m->frames, &m->pad, &m->pregap, m->pgtype, pgsub, &postgap) >= 4;
    }
    return 0;
}

static int is_audio(const meta_t* m) { return strcmp(m->type, "AUDIO") == 0; }

static void* chd_open_track(const char* path, uint32_t track) {
    chd_file* chd = NULL;
    if (chd_open(path, CHD_OPEN_READ, NULL, &chd) != CHDERR_NONE) return NULL;
    meta_t m, pick = {0};
    uint32_t fad = 150, offset = 0, largest = 0, pick_fad = 0, pick_frame = 0, pick_frames = 0;
    int found = 0;
    for (int i = 0; get_meta(chd, i, &m); i++) {
        uint32_t in_file = m.pregap > 0 && m.pgtype[0] == 'V' ? (uint32_t)m.pregap : 0;
        uint32_t start = fad + (uint32_t)m.pregap;
        int take;
        if (track == RC_HASH_CDTRACK_FIRST_DATA) take = !found && !is_audio(&m);
        else if (track == RC_HASH_CDTRACK_LAST) take = 1;
        else if (track == RC_HASH_CDTRACK_LARGEST) take = (uint32_t)m.frames > largest;
        else take = (uint32_t)m.track == track;
        if (take) {
            pick = m; found = 1;
            pick_fad = start; pick_frame = offset + in_file; pick_frames = (uint32_t)m.frames - in_file - (uint32_t)m.pad;
            if ((uint32_t)m.frames > largest) largest = (uint32_t)m.frames;
        }
        fad = start + (uint32_t)m.frames - in_file;
        offset += ((uint32_t)m.frames + 3) / 4 * 4;
    }
    if (!found) { chd_close(chd); return NULL; }
    const chd_header* hd = chd_get_header(chd);
    chd_track_t* t = calloc(1, sizeof(*t));
    t->chd = chd;
    t->hunk = malloc(hd->hunkbytes);
    t->hunknum = -1;
    t->unit_bytes = hd->unitbytes;
    t->frames_per_hunk = hd->hunkbytes / hd->unitbytes;
    t->chd_frame = pick_frame;
    t->lba = pick_fad - 150;
    t->frames = pick_frames;
    t->data_offset = strcmp(pick.type, "MODE1_RAW") == 0 ? 16 : strcmp(pick.type, "MODE2_RAW") == 0 ? 24 : 0;
    return t;
}

static size_t chd_read_sector(void* handle, uint32_t sector, void* buffer, size_t requested) {
    chd_track_t* t = handle;
    size_t total = 0;
    uint8_t* out = buffer;
    while (requested > 0) {
        if (sector < t->lba || sector - t->lba >= t->frames) break;
        uint32_t frame = t->chd_frame + (sector - t->lba);
        int64_t hunk = frame / t->frames_per_hunk;
        if (hunk != t->hunknum) {
            if (chd_read(t->chd, (uint32_t)hunk, t->hunk) != CHDERR_NONE) break;
            t->hunknum = hunk;
        }
        size_t n = requested < 2048 ? requested : 2048;
        memcpy(out, t->hunk + (frame % t->frames_per_hunk) * t->unit_bytes + t->data_offset, n);
        out += n;
        total += n;
        requested -= n;
        sector++;
    }
    return total;
}

static void chd_close_track(void* handle) {
    chd_track_t* t = handle;
    if (!t) return;
    chd_close(t->chd);
    free(t->hunk);
    free(t);
}

static uint32_t chd_first_track_sector(void* handle) {
    chd_track_t* t = handle;
    return t->lba;
}

/* rcheevos' own reader for everything but CHD; a handle remembers which reader opened it. */
static struct rc_hash_cdreader default_reader;
typedef struct { int chd; void* inner; } any_track_t;

static int is_chd(const char* path) {
    const char* dot = strrchr(path, '.');
    return dot && strcasecmp(dot, ".chd") == 0;
}

/* rcheevos' default reader opens through open_track_iterator (open_track is unset in v12.5). */
static void* any_open(const char* path, uint32_t track, const struct rc_hash_iterator* iterator) {
    void* inner = is_chd(path) ? chd_open_track(path, track) : default_reader.open_track_iterator(path, track, iterator);
    if (!inner) return NULL;
    any_track_t* h = malloc(sizeof(*h));
    h->chd = is_chd(path);
    h->inner = inner;
    return h;
}

static size_t any_read(void* handle, uint32_t sector, void* buffer, size_t bytes) {
    any_track_t* h = handle;
    return h->chd ? chd_read_sector(h->inner, sector, buffer, bytes) : default_reader.read_sector(h->inner, sector, buffer, bytes);
}

static void any_close(void* handle) {
    any_track_t* h = handle;
    if (!h) return;
    if (h->chd) chd_close_track(h->inner); else default_reader.close_track(h->inner);
    free(h);
}

static uint32_t any_first_sector(void* handle) {
    any_track_t* h = handle;
    return h->chd ? chd_first_track_sector(h->inner) : default_reader.first_track_sector(h->inner);
}

static int ready = 0;

JNIEXPORT jstring JNICALL
Java_com_brumeh_pocketbolts_achievements_RaHash_hash(JNIEnv* env, jclass cls, jint console, jstring jpath) {
    if (!ready) {
        rc_hash_get_default_cdreader(&default_reader);
        struct rc_hash_cdreader reader = {0};
        reader.open_track_iterator = any_open;
        reader.read_sector = any_read;
        reader.close_track = any_close;
        reader.first_track_sector = any_first_sector;
        rc_hash_init_custom_cdreader(&reader);
        ready = 1;
    }
    const char* path = (*env)->GetStringUTFChars(env, jpath, NULL);
    char hash[33] = {0};
    int ok = rc_hash_generate_from_file(hash, (uint32_t)console, path);
    (*env)->ReleaseStringUTFChars(env, jpath, path);
    return ok ? (*env)->NewStringUTF(env, hash) : NULL;
}

/* Cartridge games inside a zip: the app unzips the game and rcheevos hashes the bytes. */
JNIEXPORT jstring JNICALL
Java_com_brumeh_pocketbolts_achievements_RaHash_hashBytes(JNIEnv* env, jclass cls, jint console, jbyteArray data) {
    jsize size = (*env)->GetArrayLength(env, data);
    jbyte* bytes = (*env)->GetByteArrayElements(env, data, NULL);
    char hash[33] = {0};
    int ok = rc_hash_generate_from_buffer(hash, (uint32_t)console, (const uint8_t*)bytes, (size_t)size);
    (*env)->ReleaseByteArrayElements(env, data, bytes, JNI_ABORT);
    return ok ? (*env)->NewStringUTF(env, hash) : NULL;
}
