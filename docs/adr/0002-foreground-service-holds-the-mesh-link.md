# ADR 0002: A foreground service with a wake lock holds the mesh link, and swiping the app away ends it

## Status

**Accepted** — 2026-12-08

Locking a phone dropped it from the mesh and unlocking brought it back. While
a link is active (hotspot started, or station connecting or connected),
`MeshService` now runs as a `connectedDevice` foreground service and holds a
partial wake lock with no timeout. Pressing Home or locking the screen keeps
the mesh running; swiping the app out of recents, or tapping Stop in the
service's notification, turns the hotspot off and disconnects the station.
Implemented in #68.

## Context

The drop was seen on 2026-12-05 on two Android 13 phones (Samsung SM-A037U
hosting, G65 joining). Home did not cause it, and exempting the app from
battery optimisation did not prevent it.

The cause is inferred, not measured: the CPU sleeps on a locked screen, the
mesh library's threads stop, and the other phone times this one out. The
library already holds a Wi-Fi lock, which makes Wi-Fi power saving the less
likely cause. After the change the drop was no longer seen on the same two
phones. The test that would isolate the cause (lock unplugged, then lock on
USB to a computer, and compare) was not run. If a phone still drops on lock
with the service running, this decision's premise is wrong and should be
revisited before adding more locks.

## Alternatives considered

- **Keep the mesh running after the app is swiped away, with Stop as the only
  way to end it.** This was the first answer on 2026-12-05 and was reversed the
  same day. A session someone forgot about would hold the wake lock until the
  battery ran out.
- **A wake lock with a timeout.** It satisfies the lint warning and brings the
  drop back once it expires. The lock is instead bounded by the link: it is
  released when the last link ends, on Stop, and on swipe-away.
- **A wake lock without a service.** Android can kill or freeze a background
  process at any time, and the hotspot and the joined network both die with
  the process. The notification is also what tells the user the phone is
  spending battery.

## Consequences

- A phone that is hosting or joined does not let its CPU sleep. Battery drain
  while connected is the accepted cost, and the notification with its Stop
  action is the user's control over it.
- Closing the app from recents ends the connection. The help text has to say
  so.
- Publishing to the Play Store needs a declaration for the `connectedDevice`
  foreground service type.
- Android 12+ refuses a foreground-service start from the background. A
  station link that is lost and returns while the app is in the background
  therefore runs without the service, and can drop on lock, until a link next
  becomes active with the app open.
- A force stop or a reboot still ends the mesh. Rejoining without a QR scan is
  separate work.
