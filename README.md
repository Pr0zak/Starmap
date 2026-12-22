<p align="center">
  <img src="docs/starmap-logo.svg" width="120" alt="Starmap logo">
</p>

<h1 align="center">Starmap</h1>

<p align="center">
  A point-and-identify star map for Android. Hold your phone up to the sky and
  Starmap shows what's there — labelled in real time — and moves with the phone.
</p>

## Screenshots

<p align="center">
  <img src="docs/screenshot-sky.png" width="24%" alt="Sky view">
  <img src="docs/screenshot-aircraft.png" width="24%" alt="Live aircraft overhead">
  <img src="docs/screenshot-radar.png" width="24%" alt="Radar mode">
  <img src="docs/screenshot-info.png" width="24%" alt="Object information">
</p>

## How it works

Starmap uses your phone's location and motion sensors (compass, accelerometer and
gyroscope) to work out which patch of sky the back of your phone is pointing at,
then draws everything in that direction:

- **Stars** — thousands of stars (up to ~41,000), sized by brightness, in their
  true colours, with the brighter ones labelled.
- **Constellations** — the classic star-figure lines and names.
- **Planets** — Mercury through Neptune, along the ecliptic.
- **Asteroids** — the brightest minor planets (Vesta, Ceres, Pallas…), optionally
  with their track across the stars.
- **Comets** — famous and current comets (Halley, Hale-Bopp, Pons-Brooks…), drawn
  with a tail and an optional track.
- **Sun & Moon** — including the Moon's current phase.
- **Meteor showers** — the radiant of any shower active tonight, with its peak.
- **Deep-sky objects** — all 110 Messier galaxies, nebulae and clusters.
- **Milky Way** — the soft galactic glow along the band.
- **Satellites** — the International Space Station and the Starlink fleet.
- **Aircraft** — live nearby planes and helicopters from ADS-B; tap one for its
  type, altitude, speed, heading, distance, route (origin → destination) and a photo.
- **Landmarks** — nearby cities, airports and radio towers on the horizon
  (OpenStreetMap), with an adjustable range and per-type filters; aim at one to read it.
- **Radar mode** — a top-down "scope" centred on you, plotting nearby aircraft and
  landmarks by true bearing and distance, with range rings, a compass, North-up or
  heading-up, altitude-coloured traffic and a live aircraft list.
- **Reference lines** — the ecliptic, celestial equator and an RA/Dec grid.
- **Horizon & compass** — a horizon line and N/E/S/W markers.
- **Time machine** — scrub the sky to any date and time, or run a time-lapse.
- **Realistic sky** — daytime-blue and twilight backgrounds, plus atmospheric
  refraction that lifts objects near the horizon.
- **Augmented reality** — overlay the map on the live camera view.
- **Ask about this** — on phones with Gemini Nano (such as the Pixel 9, 10 and 11), get a
  plain-word answer about something you tapped or searched for, and ask follow-up
  questions. Answers are written on the phone and can be wrong. Settings has a switch
  and shows whether your phone supports it.
- **Field-of-view rings** — Telrad, binocular and eyepiece guides at screen centre.

Everything is worked out on the device from the current time and your location, so
it stays accurate through the night and wherever you travel.

## Using it

- **Point** the phone where you want to look — the labels follow.
- **Search** (magnifier icon) for any star, planet, asteroid, comet, constellation,
  deep-sky object or the ISS by name — even nicknames like "Big Dipper". The sky then guides you to
  it with a marker, or an arrow pointing the way.
- **Tap anything** — a star, planet, the Moon, a comet, a satellite or an
  aircraft — to identify it and see its details.
- Tap the **camera** icon for augmented reality: the sky drawn over the live view.
- Tap the **plane** icon for **radar mode** — a top-down scope centred on you with
  aircraft and landmarks plotted by range; tap a blip or a list row for details, and
  switch between North-up and heading-up.
- Tap the **clock** to open the time machine — jump or time-lapse to any moment,
  then **Now** to snap back to live.
- **Pinch** to zoom; switch to **manual mode** (hand icon) to drag around the sky
  without moving the phone.
- Rotate to **landscape** any time.
- Open **Settings** to choose exactly what to show, set ranges for **aircraft** and
  **landmarks** (and which landmark types appear), turn on a **night-vision red
  mode**, set your location by hand, and more.

The core sky works fully **offline** — the star, constellation, asteroid, comet,
Milky Way and deep-sky data is built into the app. Location is used only to line the sky up with
where you are; the motion sensors only to follow where the phone is pointing.
Satellites, live aircraft and landmarks need an internet connection.
