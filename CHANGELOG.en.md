# Versions

## 1.9.1

- **Every Île-de-France metro, tram and bus is there** when looking at a single line. Some trips arrive without the official number of their line: they were left out, and line 1 only showed three.
- A TER announced by two networks no longer appears twice.
- From afar, vehicles are larger and easier to read.

## 1.9.0

- **Everything that runs, live on the map.** Metros, RER, trains, TGV, Intercités, trams and buses move, stop at the platform and leave again before your eyes. In Île-de-France and wherever a network publishes its times, without any key.
  - Touch a vehicle: the map follows it, its route is drawn, and you read its next stop, its departure, its delay. “On board” looks at it up close, in its direction of travel.
  - Choose what you want to see, a single line, or a vehicle from the list.
  - It is everywhere: a button on the map, “Live” next to every line in the search, the Traffic tab, a line's page and a vehicle's sheet. A train number, such as “TGV 8649”, finds it if it is on its way.
  - Positions are computed from the times, live when the network gives them. A vehicle without news is paler, and its sheet says so.
- With an Île-de-France Mobilités key, an Île-de-France line is read at the source.
- A vehicle no longer disappears from the map while it is stopped.

## 1.8.2

- **One file for every device, from Android 8 to Android 17.** It now holds all four Android processors, 32 and 64-bit, a signature that older installers can read too, and requires no hardware at all, not even a touchscreen.
- Each version is now opened by a robot on every version of Android in between, 12 included.
- Removing the old app brings you back to Around, and notes for a version that is not out yet are no longer announced.

## 1.8.1

- Some phones stop the old app from waking up by itself: the takeover now says so and offers to open it. Come back here, and everything arrives.

## 1.8.0

- **Everything is called Around, down to the phone itself.** The package name is `io.github.joynix28.around`, and so is the code. To Android, this is therefore a different app from the previous one.
  - It installs next to the old one. When first opened, it takes over your places, trips, stops, settings and keys, and says what has arrived. The keys stay encrypted, and nothing goes through the internet.
  - It then offers to remove the old one, which stops alerting you by itself.
  - Android does not move widgets: the app keeps their list, and one touch places them again, set up as before.
  - Is the old one too old to hand everything over? The update it needs can be fetched from here.
- Android will ask you again for location and notifications: only it can grant them.

## 1.7.3

- **Moving to the new Around.** On the phone, the app was still called `io.github.joynix28.idfmium`. What comes next is called `io.github.joynix28.around`, and to Android that is another app: this version gets things ready.
  - As soon as it is out, it installs from here, next to this one.
  - It comes and takes over your places, trips, settings and keys. Only it can: its signature is checked, and nothing goes through the internet.
  - Once everything has moved, this one stops alerting you and offers to remove itself.

The app shows these notes in English, Spanish, Italian, German, Dutch and Portuguese. The whole history, since the first version, is in [French](CHANGELOG.md).

## 1.7.2

- "Hospital" gives the real hospitals and clinics around you, taken from the French national maps, no longer consulting rooms and care homes. "Supermarket" leaves small grocers aside.
- An update shows up at the top of the home screen.
- A row of choices no longer hides what comes before the one selected.
- A departure more than an hour away reads "in 1 h 19", not "79 min".

## 1.7.1

- **Around you, without a key.** "Pharmacy", "supermarket", "restaurant": the nearest first, with their street and distance, from the French national business register. One tap is enough, from the search page. "Pharmacie Tarbes" works too.
- **Every screen reviewed, one by one.**
  - White buttons vanished on white: the days and times of a departure, the trip options, the timetable, the theme. Now you see them.
  - The trip options keep their buttons at the bottom, instead of cutting them.
  - On the station screen, the phone's clock is written in white: it got lost in the dark blue.
  - The page fades under the bottom bar, instead of leaving bits of text sticking out.
  - On the aerial view, the map buttons stay light.
  - At night, a switch that is off can be seen in the trip options.
  - During guidance, the arrow of the next turn is sharp, and a delay is no longer announced twice.
  - In the widget gallery and the timetables, the row always shows what is selected.
- Within a few moments, walking comes before the bus: five minutes on foot beat five minutes waiting for the 73.
- A trip written in one go, "Tarbes Verdun to gare", now shows only that trip.

## 1.7.0

- **The app is now called Around.** New name, new icon: a globe, a pin, and a train going round it. Your places, keys and widgets stay where they are.
- **It updates itself, with your consent.** A new version shows up on the home screen: read what it changes, download it and install it without leaving the app. An interrupted download picks up where it stopped. Before installing, the app checks that the file is whole and that it really comes from here.
- **"Where it works" is now a globe.** Spin it, pinch to go down to a town or see the whole Earth again. Touch the United States, Japan or Portugal: the country opens, with its towns. Where nothing has been checked, it says so.
- The map on the home screen also zooms out to the whole world.
- In search, a district of the town you are in is no longer taken for a faraway town, and a small town no longer shows its neighbour's stations.
- The assistant understands "no big buses", "local buses only" and "no coaches".
