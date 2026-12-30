package com.gregmking.modemade.music

/** A choice saved or restored from the other skin has no effect where Settings doesn't offer it. */
internal fun usesWallpaperColors(choice: Boolean?): Boolean =
    choice?.takeIf { OFFERS_WALLPAPER_COLORS } ?: SelectedSkin.defaultDynamicColor
