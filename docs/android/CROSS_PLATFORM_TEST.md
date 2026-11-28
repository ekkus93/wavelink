# Cross-platform test harness and UI evidence

Agent 3: the Android branch exposes a test-only process entry point using actual PhoneConnection / PhoneWireSession / FrameCodec. Build from repository root:
    kotlinc android/protocol/src/main/kotlin/io/github/ekkus93/wavelink/protocol/*.kt android/protocol/src/test/kotlin/io/github/ekkus93/wavelink/protocol/StdioReceiver.kt -include-runtime -d /tmp/wavelink-phone.jar
    java -cp /tmp/wavelink-phone.jar io.github.ekkus93.wavelink.protocol.StdioReceiverKt

Use binary stdin/stdout duplex pipes to the real Linux candidate sender. No production network listener. Stderr emits per-epoch synthetic packet/sample counts. Synthetic approval is test-only; engine counts packets and does not decode Opus. Android instrumentation separately executes actual JNI decode and AudioTrack with a pinned Opus fixture, muted, and checks playback head advance, bounds and epoch retirement. Compose instrumentation renders explicit fixture states, verifies actions and saves disconnected-dark, connected-dark, connected-light and diagnostics-light PNGs. CI pulls screenshots with adb run-as and attaches them to exact-SHA artifacts. UI fixtures are never production values. Tests must pass exact-head CI before claims of runtime/visual coverage.
