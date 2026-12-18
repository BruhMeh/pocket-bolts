package com.brumeh.pocketbolts.ui.theme

import androidx.compose.ui.unit.dp

/** The one set of sizes every screen uses (small screens first: the Pocket Air Mini is 640x480 dp). */
object Dimens {
    /** Every button, chip, choice, cycle row and nav item: the height floor. */
    val control = 48.dp
    /** A two-line tile: title and one status line. */
    val tile = 56.dp
    /** Every card, tile and panel corner. */
    val radius = 16.dp
    /** Between a title and its own text. */
    val tight = 4.dp
    /** Between items of one group that take no focus or draw the inset ring (list rows, the rail). */
    val gap = 8.dp
    /** Between two controls that draw the outside focus ring (chips, buttons, focusable tiles): a halo never lies over its neighbour. */
    val focusGap = 16.dp
    /** Between groups, and inside a panel or card. */
    val group = 16.dp
}
