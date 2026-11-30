<!-- worldline-map-schema=1 -->
<!-- boundary=remote-world-view -->
<!-- nonclaims=bounded-to-qualified-evidence -->
<!-- frozen-trace=aec53757fe91829f4e425428a590b703595088ed02955b01ba41179ed4969b0b -->

# M29 Remote Chunk Snapshot

Before connecting, the scenario encodes a synthetic Packet51 body with the
Protocol 14 plane layout (nibble index `(x * 16 + z) * 128 + y`, low nibble
first) and checks every block, metadata, block light, and sky light cell that
Worldline's decoder returns. It needs no mapped classes. Until 2.0 this check
compiled the mapped `NibbleArray.java`; the declarative runner never had those
classes, so the check could not compile, and the trace keeps its frozen
`oracle=mapped-nibble-array` text.

Two fresh protocol-14 clients then receive real `Packet51MapChunk` payloads
from two unmodified official servers. The adapter requires exact zlib
completion and the legacy four-plane size before exposing an immutable neutral
snapshot. Origins, block census, and content hashes remain observational.

The initial snapshot wait keeps the official connection alive with bounded
flying pulses and fails closed at both a packet ceiling and the configured
runtime deadline. This prevents packet-volume races from ending the wait before
the official server emits its first decodable Packet51.

Frozen expected signature SHA-256: `aec53757fe91829f4e425428a590b703595088ed02955b01ba41179ed4969b0b`
