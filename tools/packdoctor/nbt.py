"""Named Binary Tag and McRegion reading and writing for Beta saves, and the canonical NBT hash that version-3
lockstep traces print for tile entities and mod entities (oracles/server-simulation/common/LockstepNbt.java)."""

from dataclasses import dataclass
import gzip
from hashlib import sha256
import io
from pathlib import Path
import struct
import zlib

END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTES, STRING, LIST, COMPOUND, INTS, LONGS = range(13)
SCALAR = {BYTE: ">b", SHORT: ">h", INT: ">i", LONG: ">q", FLOAT: ">f", DOUBLE: ">d"}


@dataclass
class Tag:
    type: int
    value: object
    element: int = END  # the element type of a list

    def __getitem__(self, key):
        return self.value[key]

    def get(self, key, default=None):
        return self.value.get(key, default) if self.type == COMPOUND else default


def _string(stream):
    (size,) = struct.unpack(">H", stream.read(2))
    return stream.read(size).decode("utf-8", "surrogateescape")


def _payload(stream, kind):
    if kind in SCALAR:
        fmt = SCALAR[kind]
        return struct.unpack(fmt, stream.read(struct.calcsize(fmt)))[0]
    if kind == BYTES:
        (size,) = struct.unpack(">i", stream.read(4))
        return bytearray(stream.read(size))
    if kind in (INTS, LONGS):
        (size,) = struct.unpack(">i", stream.read(4))
        code, width = ("i", 4) if kind == INTS else ("q", 8)
        return list(struct.unpack(f">{size}{code}", stream.read(width * size)))
    if kind == STRING:
        return _string(stream)
    if kind == LIST:
        element, size = struct.unpack(">bi", stream.read(5))
        return element, [Tag(element, _payload(stream, element)) for _ in range(size)]
    if kind == COMPOUND:
        entries = {}
        while True:
            (child,) = struct.unpack(">b", stream.read(1))
            if child == END:
                return entries
            name = _string(stream)
            entries[name] = _tag(stream, child)
    raise ValueError(f"unknown NBT tag type {kind}")


def _tag(stream, kind):
    value = _payload(stream, kind)
    if kind == LIST:
        return Tag(LIST, value[1], value[0])
    return Tag(kind, value)


def read(data):
    """The root compound of uncompressed NBT bytes, as (name, Tag)."""
    stream = io.BytesIO(data)
    (kind,) = struct.unpack(">b", stream.read(1))
    if kind != COMPOUND:
        raise ValueError("NBT root is not a compound")
    name = _string(stream)
    return name, _tag(stream, COMPOUND)


def _write_string(out, text):
    raw = text.encode("utf-8", "surrogateescape")
    out.write(struct.pack(">H", len(raw)) + raw)


def _write_payload(out, tag):
    kind, value = tag.type, tag.value
    if kind in SCALAR:
        out.write(struct.pack(SCALAR[kind], value))
    elif kind == BYTES:
        out.write(struct.pack(">i", len(value)) + bytes(value))
    elif kind in (INTS, LONGS):
        out.write(struct.pack(f">i{len(value)}{'i' if kind == INTS else 'q'}", len(value), *value))
    elif kind == STRING:
        _write_string(out, value)
    elif kind == LIST:
        out.write(struct.pack(">bi", tag.element, len(value)))
        for item in value:
            _write_payload(out, item)
    elif kind == COMPOUND:
        for name, child in value.items():
            out.write(struct.pack(">b", child.type))
            _write_string(out, name)
            _write_payload(out, child)
        out.write(b"\0")
    else:
        raise ValueError(f"unknown NBT tag type {kind}")


def write(name, root):
    out = io.BytesIO()
    out.write(struct.pack(">b", COMPOUND))
    _write_string(out, name)
    _write_payload(out, root)
    return out.getvalue()


def read_file(path):
    """A gzip-compressed NBT file such as level.dat or a player file."""
    return read(gzip.decompress(Path(path).read_bytes()))


def write_file(path, name, root):
    Path(path).write_bytes(gzip.compress(write(name, root), mtime=0))


def canonical(tag):
    """LockstepNbt's encoding: compound keys in String.compareTo order, lists with their element type."""
    out = io.BytesIO()

    def emit(item):
        out.write(struct.pack(">b", item.type))
        if item.type == COMPOUND:
            for key in sorted(item.value, key=lambda k: k.encode("utf-16-be")):
                raw = key.encode("utf-8")
                out.write(struct.pack(">H", len(raw)) + raw)
                emit(item.value[key])
            out.write(b"\0")
        elif item.type == LIST:
            out.write(struct.pack(">bi", item.element, len(item.value)))
            for element in item.value:
                emit(element)
        else:
            _write_payload(out, item)

    emit(tag)
    return out.getvalue()


def trace_hash(tag):
    return sha256(canonical(tag)).hexdigest()[:16]


class Region:
    """One McRegion .mcr file: up to 32 x 32 chunks, each a zlib or gzip compressed NBT compound."""

    def __init__(self, path):
        self.path = Path(path)
        data = self.path.read_bytes()
        self.chunks, self.stamps = {}, {}
        for index in range(1024):
            offset, = struct.unpack(">I", b"\0" + data[index * 4:index * 4 + 3])
            count = data[index * 4 + 3]
            if not offset or not count:
                continue
            start = offset * 4096
            length, compression = struct.unpack(">ib", data[start:start + 5])
            body = data[start + 5:start + 4 + length]
            raw = zlib.decompress(body) if compression == 2 else gzip.decompress(body)
            self.chunks[index] = read(raw)
            self.stamps[index] = struct.unpack(">i", data[4096 + index * 4:4100 + index * 4])[0]

    def save(self, path=None):
        """Write every chunk zlib-compressed, packed from sector 2 in index order."""
        header, stamps, body = bytearray(4096), bytearray(4096), bytearray()
        sector = 2
        for index in sorted(self.chunks):
            name, root = self.chunks[index]
            packed = zlib.compress(write(name, root))
            record = struct.pack(">ib", len(packed) + 1, 2) + packed
            record += b"\0" * (-len(record) % 4096)
            count = len(record) // 4096
            header[index * 4:index * 4 + 4] = struct.pack(">I", sector)[1:] + bytes([count])
            stamps[index * 4:index * 4 + 4] = struct.pack(">i", self.stamps.get(index, 0))
            body += record
            sector += count
        Path(path or self.path).write_bytes(bytes(header) + bytes(stamps) + bytes(body))


def regions(world):
    """Every region file of a world folder, overworld first, as (dimension, path)."""
    world = Path(world)
    found = [(0, p) for p in sorted((world / "region").glob("*.mcr"))]
    for folder in sorted(world.glob("DIM*")):
        found += [(int(folder.name[3:]), p) for p in sorted((folder / "region").glob("*.mcr"))]
    return found
