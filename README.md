# ShizuCallRecorder API

ShizuCallRecorder API that dialers and automation tools can use to integrate with us.

The goal of the library is to provide a stable known protocol that third-party dialers/others can implement to share and control ShizuCallRecorder.

The API has been designed to be independent of ShizuCallRecorder. It will work with any of its forks, provided they still follow the core logic of our protocol.

## Installation

You can include the library using JitPack or as a Git submodule. I have looked into Maven Central, but it seems like a hassle, require me to create a new account and agree to terms that include sharing some data. Didn't read it all in full details and looked more into the company.

## JitPack

Add JitPack to `settings.gradle.kts` using `exclusiveContent` so Gradle only fetches this artifact from JitPack and excludes it from all other repositories:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        exclusiveContent {
            forRepository {
                maven("https://jitpack.io")
            }
            filter {
                includeModule("com.github.kitsumed", "shizucallrecorder-api")
            }
        }
    }
}
```

Add the dependency to your module `build.gradle.kts`:

```kotlin
dependencies {
    implementation("com.github.kitsumed:shizucallrecorder-api:1.0.0")
}
```

- **Use GitHub release tag versions** (e.g., `1.0.0`). This repository has **GitHub immutable releases** enabled, which also locks release tags so they cannot be moved or overwritten after publishing. 
> Tips: Lock the checksums by optionally running `./gradlew --write-verification-metadata sha256` and commit `gradle/verification-metadata.xml` so unexpected artifact changes fail the build. You would need to update the sha256 after every library update.

## Github Submodule

Add the repository as a submodule and check out a release tag (e.g., `1.0.0`):

```bash
git submodule add https://github.com/kitsumed/ShizuCallRecorder-api.git external/ShizuCallRecorder-api
git -C external/ShizuCallRecorder-api checkout 1.0.0
```

Include it as a composite build in `settings.gradle.kts` so it keeps its own `gradle/libs.versions.toml` (avoiding alias clashes with your project) and substitutes the module dependency directly:

```kotlin
includeBuild("external/ShizuCallRecorder-api") {
    dependencySubstitution {
        substitute(module("com.github.kitsumed:shizucallrecorder-api"))
            .using(project(":api"))
    }
}
```

Add the dependency to your module `build.gradle.kts` (no JitPack repository needed):

```kotlin
dependencies {
    implementation("com.github.kitsumed:shizucallrecorder-api:1.0.0")
}
```

- **Cloning:** use `git clone --recurse-submodules <your-repo>` (or run `git submodule update --init --recursive` afterward).
- **Updating:** run `git -C external/ShizuCallRecorder-api fetch --tags && git -C external/ShizuCallRecorder-api checkout <new-tag>`, then commit the updated submodule pointer.
- **Note:** This builds `:api` from source, so your environment needs JDK 17 and Android SDK 37 installed. (May change in the future)


## Integration

Please add the `shizucallrecorder-api` topic to your GitHub repository if you use the library so our users can find your project more easily.

See [IMPLEMENTATION.md](IMPLEMENTATION.md) for client (third-party dialer) and server (ShizuCallRecorder & forks) integration guides.

## Wire Protocol Summary

> [!NOTE]
> The underlying `Messenger` + `Bundle` contract uses only primitive values. If you fork this API and make your own edits, please keep changes to the protocol **non-destructive** (add new keys, operations, or events rather than modifying or removing existing ones). That way, the "basic" version of the API (us) can still understand your messages to a limited degree, keeping compatibility intact across the whole network of apps that depend on it.

There are three message types:

- `MSG_REQUEST = 1` (client → server), `replyTo` = client `Messenger`
- `MSG_RESPONSE = 2` (server → client) (only used as a reply to `MSG_REQUEST`)
- `MSG_NOTIFICATION = 3` (server → client)

See [ApiContract.kt](api/src/main/java/com/kitsumed/shizucallrecorder/api/ApiContract.kt) for the full list of operations, Bundle keys, and notification events.
The protocol is designed to degrade gracefully at unknown keys, so that it stays somewhat compatible if it's facing an updated version or with forks of the API.

## License

```
Copyright 2026-present Kitsumed (Med)

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```