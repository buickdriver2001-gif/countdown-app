#!/usr/bin/env python3
"""A small reader for binary FBX files (version 7.x): the node tree with its properties, arrays unpacked.
Only what Wanderstar's creature converter needs. Read untrusted files with care: sizes are checked as they're read.
"""
import struct, zlib


class Node:
    __slots__ = ("name", "props", "children")

    def __init__(self, name, props, children):
        self.name = name; self.props = props; self.children = children

    def find(self, name):
        for c in self.children:
            if c.name == name: return c
        return None

    def all(self, name):
        return [c for c in self.children if c.name == name]

    def __repr__(self):
        return "Node(%s, %d props, %d children)" % (self.name, len(self.props), len(self.children))


ARRAY = {b"f": ("f", 4), b"d": ("d", 8), b"l": ("q", 8), b"i": ("i", 4), b"b": ("b", 1)}


def read(path):
    data = open(path, "rb").read()
    if not data.startswith(b"Kaydara FBX Binary  \x00"):
        raise ValueError("not a binary FBX")
    version = struct.unpack_from("<I", data, 23)[0]
    wide = version >= 7500
    pos = 27
    n = len(data)

    def prop(p):
        t = data[p:p + 1]; p += 1
        if t == b"Y": return struct.unpack_from("<h", data, p)[0], p + 2
        if t == b"C": return data[p] != 0, p + 1
        if t == b"I": return struct.unpack_from("<i", data, p)[0], p + 4
        if t == b"F": return struct.unpack_from("<f", data, p)[0], p + 4
        if t == b"D": return struct.unpack_from("<d", data, p)[0], p + 8
        if t == b"L": return struct.unpack_from("<q", data, p)[0], p + 8
        if t in ARRAY:
            fmt, sz = ARRAY[t]
            count, enc, clen = struct.unpack_from("<III", data, p); p += 12
            if p + clen > n: raise ValueError("array runs past the end")
            raw = data[p:p + clen]; p += clen
            if enc == 1: raw = zlib.decompress(raw)
            if len(raw) != count * sz: raise ValueError("array size mismatch")
            return list(struct.unpack("<%d%s" % (count, fmt), raw)), p
        if t in (b"S", b"R"):
            ln = struct.unpack_from("<I", data, p)[0]; p += 4
            if p + ln > n: raise ValueError("string runs past the end")
            v = data[p:p + ln]; p += ln
            return (v.decode("utf-8", "replace") if t == b"S" else v), p
        raise ValueError("unknown property type %r at %d" % (t, p - 1))

    def node(p):
        if wide:
            end, nprops, plen = struct.unpack_from("<QQQ", data, p); p += 24
        else:
            end, nprops, plen = struct.unpack_from("<III", data, p); p += 12
        if end == 0: return None, p
        if end > n: raise ValueError("node runs past the end")
        nl = data[p]; p += 1
        name = data[p:p + nl].decode("ascii", "replace"); p += nl
        props = []
        for _ in range(nprops):
            v, p = prop(p); props.append(v)
        children = []
        while p < end:
            c, p = node(p)
            if c is None: break
            children.append(c)
        return Node(name, props, children), end

    top = []
    while pos < n:
        c, pos = node(pos)
        if c is None: break
        top.append(c)
    return version, Node("root", [], top)
