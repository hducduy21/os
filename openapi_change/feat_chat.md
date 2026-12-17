# API Change — Real-time Chat Feature

**Date:** 2026-06-08
**Branch:** main
**Author:** Claude Code

---

## Overview

Each customer account now has two types of persistent chat channels for communicating with the Orivo team:

| Trigger | Channel name | Members |
|---|---|---|
| User registers | `Support` | Customer + all admins |
| Project is created | `Project: {project name}` | Customer + all admins |

All channels are created automatically — no manual creation required from either side.

---

## REST Endpoints

### Base URL
```
/api/chat
```

Authentication: all endpoints require `Authorization: Bearer <access_token>`.

---

### GET `/api/chat/channels`

Returns all channels the authenticated user is a member of, ordered newest first.

**Response `200`**
```json
{
  "success": true,
  "message": "Channels retrieved successfully",
  "data": [
    {
      "id": 3,
      "name": "Project: My Webshop",
      "type": "PROJECT",
      "projectId": 7,
      "createdAt": "2026-06-08T10:30:00"
    },
    {
      "id": 1,
      "name": "Support",
      "type": "SUPPORT",
      "projectId": null,
      "createdAt": "2026-06-08T09:00:00"
    }
  ]
}
```

`type` values: `SUPPORT` | `PROJECT`
`projectId` is `null` for `SUPPORT` channels.

---

### GET `/api/chat/channels/{id}/messages`

Returns paginated message history for a channel (newest first).
The caller must be a member of the channel, otherwise `403` is returned.

**Query params**

| Param | Type | Default | Description |
|---|---|---|---|
| `page` | integer | `0` | Zero-based page index |
| `size` | integer | `50` | Messages per page |

**Response `200`**
```json
{
  "success": true,
  "message": "Messages retrieved successfully",
  "data": [
    {
      "id": 42,
      "channelId": 3,
      "senderId": 5,
      "senderName": "Nguyen Van A",
      "senderRole": "CUSTOMER",
      "content": "Hi, when will the design be ready?",
      "createdAt": "2026-06-08T10:35:00"
    },
    {
      "id": 41,
      "channelId": 3,
      "senderId": 2,
      "senderName": "Orivo Team",
      "senderRole": "ADMIN",
      "content": "We will send it by end of day.",
      "createdAt": "2026-06-08T10:20:00"
    }
  ]
}
```

> Messages are returned newest-first. Reverse the array before rendering in the UI.

`senderRole` values: `CUSTOMER` | `ADMIN`

---

### POST `/api/chat/channels/{id}/messages`

REST fallback for sending a message. Prefer the WebSocket approach for real-time UX.
The server persists the message **and** broadcasts it to all WebSocket subscribers of the channel.

**Request body**
```json
{
  "content": "Hello, I have a question about my invoice."
}
```

**Response `200`**
```json
{
  "success": true,
  "message": "Message sent successfully",
  "data": {
    "id": 43,
    "channelId": 1,
    "senderId": 5,
    "senderName": "Nguyen Van A",
    "senderRole": "CUSTOMER",
    "content": "Hello, I have a question about my invoice.",
    "createdAt": "2026-06-08T11:00:00"
  }
}
```

---

## WebSocket (STOMP)

### Connection

**Endpoint:** `ws://<host>/ws` (SockJS fallback also available at `http://<host>/ws`)

The server uses STOMP over SockJS. Use a STOMP client (e.g. `@stomp/stompjs`).

```js
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';

const client = new Client({
  webSocketFactory: () => new SockJS('http://localhost:8080/ws'),
  connectHeaders: {
    Authorization: `Bearer ${accessToken}`,
  },
  onConnect: () => {
    console.log('Connected');
  },
});

client.activate();
```

The `Authorization: Bearer <token>` header in `connectHeaders` is **required**. The connection is rejected if the token is missing or invalid.

---

### Subscribe to a channel

After connecting, subscribe to receive live messages for a specific channel:

```js
client.onConnect = () => {
  client.subscribe(`/topic/channel/${channelId}`, (frame) => {
    const message = JSON.parse(frame.body); // ChatMessageResponse shape
    console.log(message);
  });
};
```

The server validates that the subscriber is a member of the channel. Subscribing to a channel you are not a member of will cause the connection to be dropped.

---

### Send a message

```js
client.publish({
  destination: `/app/chat/${channelId}`,
  body: JSON.stringify({ content: 'Hello!' }),
});
```

The server persists the message and broadcasts a `ChatMessageResponse` to `/topic/channel/{channelId}`. All subscribers (including the sender) will receive it via the subscription callback.

---

### Full integration example

```js
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';

function connectChat(accessToken, channelId, onMessage) {
  const client = new Client({
    webSocketFactory: () => new SockJS('http://localhost:8080/ws'),
    connectHeaders: { Authorization: `Bearer ${accessToken}` },
    reconnectDelay: 5000,
    onConnect: () => {
      client.subscribe(`/topic/channel/${channelId}`, (frame) => {
        onMessage(JSON.parse(frame.body));
      });
    },
    onStompError: (frame) => {
      console.error('STOMP error', frame.headers['message']);
    },
  });

  client.activate();
  return client; // call client.deactivate() on unmount
}

function sendMessage(client, channelId, content) {
  client.publish({
    destination: `/app/chat/${channelId}`,
    body: JSON.stringify({ content }),
  });
}
```

---

## Recommended frontend flow

```
1. On login / app load
   └─ GET /api/chat/channels
      → render channel list in sidebar

2. On channel select
   ├─ GET /api/chat/channels/{id}/messages?page=0&size=50
   │   → render history (reverse array, oldest at top)
   └─ STOMP: subscribe to /topic/channel/{id}
       → append new messages in real time

3. On user sends message
   └─ STOMP: publish to /app/chat/{id}
       → received back through subscription, append to list

4. On component unmount / logout
   └─ client.deactivate()
      STOMP: unsubscribe from all channels
```

---

## Error handling

| Scenario | Behaviour |
|---|---|
| Missing / invalid JWT on STOMP CONNECT | Connection rejected (MessagingException) |
| Subscribe to channel with no membership | Connection dropped |
| REST call to channel without membership | `403 Forbidden` |
| Channel ID not found | `404 Not Found` |

---

## Data schemas

### `ChatChannelResponse`

| Field | Type | Notes |
|---|---|---|
| `id` | `Long` | |
| `name` | `String` | e.g. `"Support"` or `"Project: My Webshop"` |
| `type` | `String` | `SUPPORT` \| `PROJECT` |
| `projectId` | `Long \| null` | Only set for PROJECT channels |
| `createdAt` | `String` | ISO-8601 local datetime |

### `ChatMessageResponse`

| Field | Type | Notes |
|---|---|---|
| `id` | `Long` | |
| `channelId` | `Long` | |
| `senderId` | `Long` | |
| `senderName` | `String` | Full name of the sender |
| `senderRole` | `String` | `CUSTOMER` \| `ADMIN` |
| `content` | `String` | Message text |
| `createdAt` | `String` | ISO-8601 local datetime |

### `SendMessageRequest`

| Field | Type | Notes |
|---|---|---|
| `content` | `String` | Message text, required |
