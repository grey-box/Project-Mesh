# Glossary

The words Project Mesh uses for its own concepts. Use them in code, docs and
issues. General Android and programming terms are not listed.

## Mesh

**Node**:
Any phone on the mesh, including this one.
_Avoid_: device, client

**Peer**:
Another node, seen from this phone.
_Avoid_: remote device, neighbour

**Virtual address**:
The IPv4 address a node has on the mesh. It belongs to the phone, not to the
Wi-Fi network it is on, and it survives a restart.
_Avoid_: IP (when the Wi-Fi address could be meant)

**Hotspot**:
A phone accepting other phones onto the mesh.
_Avoid_: host, server

**Station**:
A phone that joined another phone's hotspot. One phone can be a hotspot and a
station at once, if its hardware allows it.
_Avoid_: client

**Link**:
This phone's own connection to the mesh. It is active while the hotspot is on or
the station is connecting or connected.
_Avoid_: connection, session

**Connect URI**:
The `meshrabiya://` text holding what a phone needs to join a hotspot. The QR
code is the same text as a picture.
_Avoid_: connect link

**Hop**:
One phone-to-phone step on a route through the mesh.

## People and messages

**User**:
A person's record, identified by a UUID created when the app first starts. The
name and the virtual address can change; the UUID cannot.
_Avoid_: account, profile

**Device name**:
The name a user chose, shown to peers. Onboarding asks for it as a username.
_Avoid_: username, nickname

**Conversation**:
The stored message history with one user. It exists whether or not they are on the
mesh.
_Avoid_: thread, chat (which is the screen)

**Test device**:
One of the two fake peers built into the app.
_Avoid_: test user, echo device

## Files

**Offer**:
The notice that a file is available to download. It carries the name and size,
not the contents.
_Avoid_: request

**Transfer**:
One file's journey from offer to completed, failed or declined. The sender's is
outgoing and the receiver's is incoming.
_Avoid_: upload, share
