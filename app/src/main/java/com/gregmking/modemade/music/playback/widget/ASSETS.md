# Playback widget assets and source

The widget's behavior is adapted from Refrain (MIT) v1.9.3 at `711d7d3b56832b8f6f97a116242ef65b163a1960` (see original `app/src/main/res/layout/widget_*.xml`, `drawable/widget_*.xml`, `drawable/ic_*.xml`, and `playback/widget/`). The covers, progress and colors are drawn by the skin (`UiSkin.widgetCover`, `widgetProgress`, `widgetRing` and `widgetPalette`). Material Symbols vectors use the Apache-2.0 notices shipped with the Material renderer.

The icons are the ones each skin supplies in Modemade UI, named again in `res/values/music_widget_icons.xml` of each flavor: Material Symbols in Material, Lucide/Feather in Nothing, per `design-nothing/ICONS.md` and `licenses/Lucide-ISC-MIT.txt` there, and drawings of its own in One UI. The layouts are original in every flavor, as are Nothing's play and pause. Widget colors, shapes and fonts come from Modemade UI, with their licenses already bundled. No proprietary OEM assets are included.
