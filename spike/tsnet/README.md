# tsnet spike

See [docs/tsnet-spike.md](../../docs/tsnet-spike.md). This package is not part
of the app build: it exists so the AAR and its measurements can be reproduced.

```sh
export ANDROID_HOME=$HOME/Android/Sdk ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/27.2.12479018
gomobile init
gomobile bind -target=android/arm64 -androidapi 26 -ldflags="-s -w" -o tsbridge.aar .
```
