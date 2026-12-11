# GPSWOX compatible API

The server answers the endpoints of the GPSWOX tracking software API under the same paths, for example
`/api/login`, `/api/get_devices` or `/api/add_geofence`. Clients written for GPSWOX can point their base URL
to this server (`http://<server>/api`). Responses use the GPSWOX JSON layout (`"status": 1` on success,
`"status": 0` with `message` and `errors` on failure, HTTP 401, 403, 404 and 422 as in GPSWOX).

## Authentication

1. `POST /api/login` with `email` and `password` (form, multipart or JSON body). The answer contains
   `user_api_hash`.
2. Send the hash with every call, as the `user_api_hash` query parameter or the `user-api-hash` header.

The hash is a Traccar access token of the user, valid for one year or until the account expires. A Traccar
session cookie or `Authorization: Bearer <token>` header also works for the GPSWOX paths.
`POST /api/one_time_token` creates a token that works once (`ott` parameter or `X-OTT` header).

Parameters can be sent in the query string, as a form, as multipart form data or as JSON. Arrays and objects
use the PHP notation of GPSWOX (`devices[]=1&devices[]=2`, `polygon[0][lat]=54.9`) or JSON values.

Two paths also exist in the Traccar API: `/api/devices` and `/api/reports/...`. They give the GPSWOX answer only
when the request carries `user_api_hash` (or a one-time token); otherwise the Traccar endpoint answers.

## Example

```
curl -X POST http://<server>/api/login -d email=user@example.com -d password=secret
curl "http://<server>/api/get_devices?user_api_hash=<hash>"
curl -X POST "http://<server>/api/add_geofence?user_api_hash=<hash>" -H "Content-Type: application/json" \
  -d '{"name":"Depot","type":"circle","center":{"lat":12.97,"lng":77.59},"radius":300,"polygon_color":"#00AB33"}'
```

## How GPSWOX objects map to Traccar

| GPSWOX | Stored as |
| --- | --- |
| Objects, object groups | Devices, groups (extra fields such as plate number or VIN are device attributes) |
| Geofences, routes | Geofences (routes are line geofences); groups are item groups |
| Map icons (POI) | Points of interest; groups are item groups |
| Alerts | Notifications with the same settings as the alert dialog of the web interface |
| Custom events | API records, checked by the alert engine on every position |
| Sensors | Computed attributes linked to the object (changing them needs administrator rights) |
| Services | Maintenance (odometer, engine hours or date) |
| GPRS and SMS templates | Saved commands (data or SMS channel) |
| Tasks | Tasks; pickup and delivery fields are task attributes |
| Sharing | A temporary read-only user per sharing link |
| Reports | API records; `generate_report` returns a download link valid for one hour (HTML, CSV, XLSX, JSON) |
| Tags, companies, task sets, call actions, broadcast messages | API records |

## Clients, permissions and sensor groups

The client dialog (Admin, Clients) stores its settings as user attributes; the server enforces them for the Traccar
API and this API:

- `role`: user, manager, demo, operator or admin. Demo accounts are read-only; operators can not change objects.
  `group_id` 5 is Operator.
- `permissions`: comma separated `feature:flags` entries with `v` (view), `e` (edit) and `r` (remove), for example
  `alerts:v,history:,device.imei:v`. Features without an entry keep all actions. Device fields use the `device.`
  prefix. Managers can only pass on actions they have. The `permissions` object of `login` and `get_user_data`
  follows the same matrix.
- `loginPeriods`: seven hex masks, Monday first, bit N allows the hour N in the time zone of the client. Outside
  these hours login and running sessions are refused.
- `objectsList`: JSON with the columns, sort and page size of the objects table (map, Objects list button).
- `activeMapStyles`: maps offered to the client.

`POST /api/users/{id}/token` returns an API hash of a managed client, `POST /api/users/{id}/welcome` sends the
"Account created" e-mail (needs SMTP).

Sensor groups (Admin, Sensor groups) are item groups of type `sensor`; `attributes.sensors` lists computed attribute
templates. Applying a group in the Sensors tab of an object links the matching computed attributes, creating them
once and sharing them between objects.

## Limits

- Dash cam: live video and photo requests work for devices whose protocol supports video commands
  (JT808 / JT1078). File lists, replay, intercom and video upload answer 404 as unavailable features.
- Secondary credentials and the SMS gateway app queue are not available (404 or an empty list).
- Report e-mails, password reminder and registration e-mails need SMTP settings on the server.
- PDF reports are generated as HTML.
- `destroy_events` deletes the events given in `id`; it does not delete all events of the account.
- Address search (`address/search`, `address/autocomplete`) uses OpenStreetMap Nominatim.
- Expiration and due dates (users, objects, sharing links, tasks) must be between 1970-01-02 and 2037-12-31,
  the range of SQL `TIMESTAMP` columns in MySQL; other dates answer 422. A sharing link without an expiration
  date lasts until 2037-12-31 (or until the owner account expires).
