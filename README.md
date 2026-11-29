# HushPath

## Running the backend

```
./gradlew :backend:run
```

The server listens on port 8080.

### JWT secret

The backend signs login tokens with the secret in the `HUSHPATH_JWT_SECRET` environment variable.

- **Not set:** the server makes a random secret each time it starts, so everyone is signed out when it restarts.
- **Set:** the secret must be at least 32 bytes long, or the server refuses to start. To generate one:

  ```
  openssl rand -base64 32
  ```
