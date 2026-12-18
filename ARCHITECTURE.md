# Architecture

How the parts of Project Mesh fit together: enough to know which file to open.
The details are in the code and its KDoc, and the reasons behind the larger
choices are in [docs/adr](docs/adr). Words such as *node*, *peer* and
*transfer* are defined in [GLOSSARY.md](GLOSSARY.md).

## The two networks

Project Mesh is an ordinary HTTP app running on an unusual network.

- **The mesh** comes from [Meshrabiya](https://github.com/UstadMobile/Meshrabiya).
  Its `AndroidVirtualNode` starts hotspots, joins other phones, and routes
  traffic between them. Each phone gets a virtual address, which it keeps across
  restarts.
- **The app's traffic** is HTTP over that mesh. Every phone runs an `AppServer`
  and calls its peers' servers with OkHttp. The shared `OkHttpClient` is built on
  the node's socket factory, which is what makes a request to a virtual address
  travel over the mesh. Use that client for every call to a peer.

```mermaid
flowchart TD
    UI[Compose screens] --> VM[ViewModels]
    VM --> Settings[SettingsRepository]
    VM --> Repos[UserRepository and ConversationRepository]
    VM --> Server[AppServer]
    VM --> Node[AndroidVirtualNode]
    VM --> Status[DeviceStatusManager]
    Node --> Reporter[PeerReporter]
    Reporter --> Status
    Status --> Server
    Server --> Repos
    Repos --> DB[(MeshDatabase)]
    Server -- HTTP through the node --> Peer[AppServer on another phone]
```

## Where things live

Packages are under `app/src/main/java/com/greybox/projectmesh/`.

| Package | Contents |
| --- | --- |
| `app/`, `arch/`, `navigation/` | The app shell: `AppViewModel`, the `StateViewModel` contract, routes and the bottom bar |
| `views/`, `viewModel/` | Every screen except chat, and their ViewModels |
| `messaging/` | Chat: screens, ViewModels, message and conversation storage, handling of incoming messages |
| `server/` | `AppServer`: the HTTP server, the calls to peers, and file transfers |
| `mesh/` | The foreground service that keeps the link alive, and `PeerReporter`, which reports peers coming and going |
| `data/`, `db/`, `user/` | Settings, the Room database, and known users |
| `components/`, `ui/theme/` | Reusable composables and design tokens |
| `testing/` | The built-in test devices. This ships in the app; unit tests are in `app/src/test/` |
| `debug/`, `logging/` | Crash screen and release logging |
| `extension/`, `util/` | Helpers |

`GlobalApp` holds the Kodein dependency graph. To find out how something is
built, or what there is only one of, look there.

## What happens at startup

1. `GlobalApp` creates this phone's UUID on first launch and builds the
   dependency graph. When the graph is ready it starts `AppServer` and
   `MeshServiceController`, so the server runs whichever screen is open.
2. `MainActivity` turns the launch Intent into a `DeepLink`, once, and hands it to
   `AppViewModel`.
3. `AppViewModel` decides what to show: onboarding on a first run, otherwise
   `AppNavHost`.

## How a peer becomes known

1. Meshrabiya reports which nodes it can hear, through the node's state.
2. `PeerReporter` passes peers that appear or disappear to `DeviceStatusManager`,
   which holds who is online.
3. `DeviceStatusManager` checks the peer with `/ping`, then asks `AppServer` to
   fetch `/myinfo`: the peer's UUID and name.
4. `AppServer` saves the user and creates the conversation.

`GlobalApp` starts `PeerReporter` with the process, so a new peer reaches the chat
list whichever screen is open.

## How a message travels

1. `ChatScreenViewModel` saves the message to Room, so it appears immediately.
2. If the peer is online, `AppServer` posts it as JSON to the peer's `/chat`.
3. The peer's `AppServer` validates it, `MessageNetworkHandler` finds the
   conversation, and it is saved to Room there.
4. Both screens update because they observe Room, not because anything tells them.

A failed send is marked on screen for as long as that chat stays open. Nothing
queues it or tries again.

## How a file travels

The receiver pulls the file. The sender never pushes it.

1. The sender posts an offer to `/send` with the file's name, size and transfer
   id, and sends an ordinary chat message announcing it.
2. The receiver lists the offer as pending and raises a notification.
3. Accepting downloads the bytes from the sender's `/download/` endpoint into the
   app's private storage. Declining calls `/decline/`.

The sender therefore has to stay on the mesh, with the app running, until the
download ends.

## Routes between phones

Every phone serves these routes from `AppServer.serve()`, on port 9614
(`DEFAULT_PORT`). Phones running different versions of the app talk to each
other, so a change to a route, or to the type it carries, has to be one an older
phone still understands.

| Route | Request | Reply | Called by |
| --- | --- | --- | --- |
| `GET /ping` | Nothing | `PONG` | `checkDeviceReachable()`, from `DeviceStatusManager` |
| `GET /myinfo` | Nothing | This phone's `UserEntity` as JSON, with `address` set to its virtual address | `requestRemoteUserInfo()` |
| `POST /updateUserInfo` | The sender's `UserEntity` as JSON | `{"status":"OK"}`, or 400 when the UUID or name is blank | `pushUserInfoTo()`, after a device name change and from the Network tab |
| `POST /chat` | A `Message` as JSON, checked against `JSONSchema` | `OK`, or 400 | `sendChatMessageWithStatus()` |
| `POST /send` | Empty body. Query: `id`, `filename` (URL-encoded, a plain name with no path), `size`, `from` (the sender's virtual address) | `OK`, or 400 | `addOutgoingTransfer()` |
| `GET /download/{id}` | Nothing | The file's bytes | `acceptIncomingTransfer()` |
| `GET /decline/{id}` | Nothing | `OK` | `onDeclineIncomingTransfer()` |
| `GET /getDeviceName` | Nothing | The device name as plain text | `sendDeviceName()`, which nothing calls |

- **`Message` and `UserEntity` are Room entities and wire types at once.** A
  changed field changes the database schema and the protocol together.
- **Routes match by prefix.** A new route whose name starts with an existing one,
  such as `/chatHistory`, is handled as `/chat`. Give it a name that starts
  differently.

## What is stored, and where

| Data | Where |
| --- | --- |
| Messages, conversations, users | Room, in `MeshDatabase` |
| Settings, the phone's UUID, whether onboarding is done | Two SharedPreferences files, owned by `SettingsRepository` |
| Virtual address, remembered networks | DataStore, shared with Meshrabiya |
| Received files | App-private storage, each with a `.rx.json` file describing the transfer |

Room falls back to a destructive migration. Raising the database version without
writing a migration deletes every user's messages instead of failing.

## Things that surprise people

- **A received message carries the receiver's clock.** The sender's timestamp is
  dropped on arrival, because sorting by two phones' clocks put messages out of
  order.
- **Your own messages have the sender `"Me"`.** Unread counts depend on it.
- **A conversation's id is both phones' UUIDs, sorted and joined**, so each side
  works out the same id alone.
- **`chatScreen/{ip}` takes an IP address or a conversation id.** An address opens
  the live chat. An id opens the stored one, which works with the peer gone.
- **Two fake peers are always there**, in release builds too. One echoes what you
  send and one is always offline. See `TestDeviceService`.
