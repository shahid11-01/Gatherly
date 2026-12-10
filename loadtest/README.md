# Gatherly load test

Two equivalent scripts with the same request mix:

| Weight | Request |
|---|---|
| 30% | `GET /api/event/eventAll/{0..3}` (browse) |
| 10% | `GET /api/event/featured/0` |
| 10% | `GET /api/event/nearby/0` |
| 30% | `GET /api/event/{id}` (detail) |
| 10% | `POST /api/participant/join/{id}` (400/409 answers count as normal business results) |
| 10% | `GET /api/auth/user/me` (profile) |

Each virtual user waits 50 to 250 ms between requests. Setup signs up `lt-<n>@loadtest.local` users,
logs them in (not measured) and creates 60 events.

## Never against the real schema

Run a **separate** backend instance on another port that uses the `gatherly_test` schema,
Redis database 1 and a temporary image folder:

```sh
java -jar build/libs/Gatherly-0.0.1-SNAPSHOT.jar --server.port=9699 \
  "--spring.datasource.url=jdbc:mysql://localhost:3307/gatherly_test?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true" \
  --spring.data.redis.database=1 --global.var.image-dir=<temp folder> --admin.email=
```

## Run

```sh
# Node 18+ (no dependencies)
node loadtest/run.mjs --base http://localhost:9699 --vus 100 --duration 60 --users 500 --out result.json
# or k6
k6 run -e BASE=http://localhost:9699 -e VUS=100 -e USERS=500 loadtest/gatherly.k6.js
```

Both scripts refuse to run against a non-local URL.

## Clean up afterwards

Delete the rows from `gatherly_test` (children first: inquiry, event_participant, event_image, event, users),
run `redis-cli -n 1 flushdb` and remove the temporary image folder.
