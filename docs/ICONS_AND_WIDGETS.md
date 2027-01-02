# Icons, widgets and glass (0.24)

## Icons

Apple's icons are layers: a ground that gets slightly darker toward its foot, and a symbol of glass on it with a soft shadow and light along its upper edge. `IconGlass.kt` makes that of any Android icon.

1. **Shape.** Every icon fills Apple's rounded square. Nothing sits on a white plate, and no round or freely shaped icon is left.
2. **Taking apart.** Newer icons come in two layers. From an older one, a single picture, the symbol is lifted off if its ground is one colour or an even run of two. A picture that fills its tile stays the picture it is.
3. **Size.** Symbols are measured and brought to one optical size. Before, Android's own margins made some look small and others large.
4. **Glass.** The symbol gets its shadow and its lit edge, the tile its rim.
5. **Dark, Clear and Tinted** are drawn from the layers. Dark puts the coloured symbol on a dark ground. Before, the finished picture was only dimmed.

An app that is being downloaded stands on Home with a ring that fills. A new app has a blue dot before its name until it is opened, and one that came without the owner's finger has a padlock.

Checked with the icons that can be seen in a recording of the owner's phone. Those of other apps were not tested.

## Widgets

All of SKUI's own were redrawn on coloured glass: the wallpaper is bent and softened below, light falls from above, and the edge catches it. With Clear or Tinted icons they go along.

| Widget | Sizes | New |
|---|---|---|
| Clock | small, wide | Hands or figures, up to four cities, by day white and by night black, the next alarm |
| Calendar | small, wide, large, extra large | What is next on panes in the colour of its calendar, and the month with a dot under each busy day |
| Weather | small, wide, large, extra large | The sky of the place by its weather and hour, the coming hours and days |
| Batteries | small, wide | The phone and what is connected, with rings, and when it will be full |
| Now Playing | small, wide, large, extra large | The cover, its colours, how far the song is |
| Suggestions | small, wide | Four or eight apps, learned on the phone from when they are opened |
| Smart Stack | small, wide | Several widgets in one place, to leaf through. It turns to what matters: a song that plays, an event that begins, a battery that runs low |

The gallery shows each one as it will look, in every size, with what is true at the moment. Nothing in them is made up: without access or data they say what is missing.

Widgets of other apps draw themselves. SKUI rounds their corners and cannot give them glass.

## Today View and carrying several apps

Swipe right on the first page for a column of widgets, with the search above it. Hold a widget there, or use Edit, to move, resize, remove and add them. SKUI Settings, Home Screen switches it off.

While an icon is being carried, a tap with a second finger takes other apps along, and a swipe with it turns the page. They land one after the other, or together in a folder.

## Frosted glass

From the owner's sixth recording: the card under "Search or Ask", the edit menu and folders were only dark, and the icons behind them stood there sharp. The picture was compared with the bare Home Screen point by point: 0.175 of its colour came through everywhere, neither blurred nor bent. Android's blur and SKUI's lens had been joined into one effect, and on this phone that draws nothing, although each of them works alone. Now a small copy of Home is blurred first, the way Control Center has always done it, and the lens only adds its light.

Glass with words on it, which is widgets, menus, notifications and the player, now lies on the softened wallpaper. A clear lens bends the edge of a mountain into smears behind them.

## Icons since 0.28

SKUI's own set of 0.27 is gone, because it did not look as good as what it replaced. Apps have their own icons again, cut to the shape of iOS.

**Icon packs.** Settings, App Icons lists every icon pack on the phone and takes its icons, including the calendar's day. SKUI reads the list that such packs carry for other launchers (`appfilter.xml`) and nothing else of them. An app that a pack leaves out keeps its own icon. Apple's icons are Apple's and are not in SKUI.

## Widgets since 0.28

- Pulling the corner no longer makes a widget jump between two sizes. The corner is measured on the screen and not on the widget that is changing under it, and a new size has to be clearly nearer than the one it has.
- Settings, Home Screen, Weather and Clock on Top lays Home out like the iPhone in the owner's recording, and puts it back.

## Symbols since 0.28

Everything that used one of Google's Material symbols now takes it from `Signs.kt`: round ends, one thickness, solid for things and lines for actions, a little stronger than drawn so that
they go with Inter beside them. They are made when first wanted. The library with several thousand Material symbols is no longer part of the build.

The corner of icons, folders and tiles is 26% of their width, as measured on iOS 27 on two devices. It was 22.5%, and in five other places something else.

## Widgets with nothing to show (0.28)

A widget says what it lacks and has a button for it (`Needs.kt`): a city for the weather, answers from the web, the calendar, notification access, devices nearby. A permission is asked for
by Android and only after a touch on that button. Without internet it says so and asks again each minute. **On the Lock Screen such a widget steps aside** until it knows something. "No alarm" and "No
events" are answers and stay.

## Folders (0.28)

A folder grows out of its icon and goes back into it (`FolderStage.kt`). Pulled up or down it follows the finger, a flick closes it, and it can be turned round halfway. It holds nine apps a page.

## Widgets and Liquid Glass (0.29)

SKUI's widgets were glass in name only: a fixed colour covered 88 to 93% of it, so the slider in Settings changed nothing one could see. How much colour a widget lays over its glass now follows the slider (`GlassMix.coat`): about a sixth of it at Clear, just under half at the first setting, all of it at Tinted. As the colour goes a dark film comes, stronger over a bright photo, so that white words stay readable. Widgets of other apps still draw themselves and do not follow. Settings, Liquid Glass has a preview with two widgets.

The Batteries widget shows earbuds as soon as they are connected. If SKUI may not ask them for their level yet, it says so and a touch asks for that right (Nearby devices). The level is looked for by the name of the sound output, then among connected devices with a similar name, and last in the notification of Samsung's own app.

## Folders as on an iPhone (0.29.3)

- **Making one.** Until 0.29.2 an app had to be held within a quarter of an icon's width from the middle of the icon and its name together, and anything beside that made the icon step aside. Now it is 0.44 of the icon's width from the icon's own middle, and an icon steps aside only for a finger that lingers on its rim. Glass comes up around the icon while it shrinks a little.
- **Its name** says what is in it, by the same kinds as the App Library: Shopping, Travel, Social. If nothing fits, or the name is taken twice, it is "Folder".
- **Sorting and taking out.** An app that is held in an open folder can be put in another place there or carried out onto Home in the same movement. Touching an app while editing no longer takes it out.
- **A single app** may stay in a folder. Only when the last one is carried out is the folder gone.

## A square clock (0.29.3)

Edit Widget of the Clock has Round, Square and Figures. The square one is black with four numbers, and with a city that was chosen it shows its name and how far its time is off. In the wide widget it stands beside the day, or up to four of them side by side. With clear or tinted icons it is glass like the rest.

## Arrangements (0.30)

SKUI Settings, Home Screen, Arrangements. Ready layouts for Personal, Work, Focus, Sleep, Travel, Fitness and Most Used, built from the apps that are on the phone. Each one remembers what its owner changes in it, and a Focus can bring its own. Apps that are on none of the pages are in the App Library. "As It Was Before" brings back the layout from before the first of them.

## More of iOS 27 (0.30)

- An app held in an open folder shows its menu, and comes off once the finger moves. Held at the side of a folder with several pages, it turns the page.
- Apps that the phone has archived keep their place, with a cloud beside the name. A tap fetches them again. Needs Android 15.
- A widget for photos, with one picture or several that change.

