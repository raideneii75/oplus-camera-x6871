"""Change an Android binary manifest's app identity without rebuilding resources.

Component class names and external vendor permissions retain their original
names. Only the application's own package, permissions, providers, actions and
task affinities change. The returned aliases also update DEX string constants.
"""
import struct

ANDROID_NS = 'http://schemas.android.com/apk/res/android'
NO_INDEX = 0xffffffff
OLD_PACKAGES = ('com.oplus.camera1', 'com.oplus.camera')


def _length(data, offset, utf8):
    if utf8:
        first = data[offset]
        return ((((first & 127) << 8) | data[offset + 1], offset + 2)
                if first & 128 else (first, offset + 1))
    first, = struct.unpack_from('<H', data, offset)
    return ((((first & 32767) << 16) | struct.unpack_from('<H', data, offset + 2)[0], offset + 4)
            if first & 32768 else (first, offset + 2))


def _encode_length(value, utf8):
    if utf8:
        if value < 128:
            return bytes([value])
        if value <= 32767:
            return bytes([(value >> 8) | 128, value & 255])
        raise ValueError('Binary XML UTF-8 string is too long')
    return (struct.pack('<H', value) if value < 32768 else
            struct.pack('<HH', (value >> 16) | 32768, value & 65535))


def _pool(chunk):
    kind, header, size = struct.unpack_from('<HHI', chunk)
    if kind != 1 or header < 28 or size != len(chunk):
        raise ValueError('Invalid binary XML string pool')
    count, styles, flags, start, style_start = struct.unpack_from('<IIIII', chunk, 8)
    values = []
    for index in range(count):
        relative, = struct.unpack_from('<I', chunk, header + 4 * index)
        pos = start + relative
        length, pos = _length(chunk, pos, bool(flags & 256))
        if flags & 256:
            length, pos = _length(chunk, pos, True)
            values.append(chunk[pos:pos + length].decode('utf-8'))
        else:
            values.append(chunk[pos:pos + length * 2].decode('utf-16le'))
    return {'header': bytes(chunk[:header]), 'strings': values, 'flags': flags,
            'styles': bytes(chunk[header + 4 * count:header + 4 * (count + styles)]),
            'style_data': bytes(chunk[style_start:]) if styles and style_start else b''}


def _build_pool(pool):
    utf8 = bool(pool['flags'] & 256)
    data = bytearray()
    offsets = []
    for value in pool['strings']:
        offsets.append(len(data))
        units = len(value.encode('utf-16le')) // 2
        data.extend(_encode_length(units, utf8))
        if utf8:
            encoded = value.encode('utf-8')
            data.extend(_encode_length(len(encoded), True))
            data.extend(encoded + b'\0')
        else:
            data.extend(value.encode('utf-16le') + b'\0\0')
    data.extend(bytes(-len(data) % 4))
    header = bytearray(pool['header'])
    styles = pool['styles']
    start = len(header) + 4 * len(offsets) + len(styles)
    style_start = start + len(data) if styles else 0
    struct.pack_into('<IIIII', header, 8, len(offsets), len(styles) // 4,
                     pool['flags'] & ~1, start, style_start)
    result = header + struct.pack('<' + 'I' * len(offsets), *offsets) + styles + data + pool['style_data']
    struct.pack_into('<I', result, 4, len(result))
    return result


class BinaryManifest:
    def __init__(self, data):
        kind, header, size = struct.unpack_from('<HHI', data)
        if kind != 3 or header != 8 or size != len(data):
            raise ValueError('Invalid Android binary XML document')
        self.header = data[:header]
        self.chunks = []
        self.pool = None
        pos = header
        while pos < len(data):
            kind, header, size = struct.unpack_from('<HHI', data, pos)
            if size < header or size < 8 or pos + size > len(data):
                raise ValueError('Invalid Android binary XML chunk')
            chunk = bytearray(data[pos:pos + size])
            if kind == 1:
                if self.pool is not None:
                    raise ValueError('Duplicate XML string pool')
                self.pool = _pool(chunk)
                self.pool_index = len(self.chunks)
            self.chunks.append(chunk)
            pos += size
        if pos != len(data) or self.pool is None:
            raise ValueError('Incomplete Android binary XML document')

    def attributes(self):
        strings = self.pool['strings']
        string = lambda index: None if index == NO_INDEX else strings[index]
        for chunk in self.chunks:
            if struct.unpack_from('<H', chunk)[0] != 0x102:
                continue
            element = string(struct.unpack_from('<I', chunk, 20)[0])
            start, size, count = struct.unpack_from('<HHH', chunk, 24)
            if size < 20:
                raise ValueError('Unsupported XML attribute layout')
            attrs = []
            for number in range(count):
                pos = 16 + start + number * size
                namespace, name, raw = struct.unpack_from('<III', chunk, pos)
                value_size, _, kind, value = struct.unpack_from('<HBBI', chunk, pos + 12)
                if value_size < 8:
                    raise ValueError('Invalid XML attribute value')
                decoded = string(raw) if raw != NO_INDEX else string(value) if kind == 3 else value
                attrs.append({'name': string(name), 'namespace': string(namespace),
                              'value': decoded, 'type': kind, 'chunk': chunk, 'pos': pos})
            yield element, attrs

    def elements(self):
        return [{'element': element, **{a['name']: a['value'] for a in attrs}}
                for element, attrs in self.attributes()]

    def replace(self, attribute, value):
        strings = self.pool['strings']
        if value not in strings:
            strings.append(value)
        index = strings.index(value)
        struct.pack_into('<I', attribute['chunk'], attribute['pos'] + 8, index)
        if attribute['type'] != 3:
            raise ValueError('Expected a string manifest attribute')
        struct.pack_into('<I', attribute['chunk'], attribute['pos'] + 16, index)

    def encode(self):
        self.chunks[self.pool_index] = _build_pool(self.pool)
        result = bytearray(self.header) + b''.join(self.chunks)
        struct.pack_into('<I', result, 4, len(result))
        return bytes(result)


def rewrite_manifest(data, package, version_code):
    manifest = BinaryManifest(data)
    elements = manifest.elements()
    original = next(e['package'] for e in elements if e['element'] == 'manifest')
    if original not in (*OLD_PACKAGES, package):
        raise ValueError('Unexpected input application package: ' + original)
    aliases = {}

    def alias(value):
        for old in (*OLD_PACKAGES, package):
            if value == old or value.startswith(old + '.'):
                suffix = value[len(old):]
                replacement = package + suffix
                for previous in (*OLD_PACKAGES, package):
                    aliases[previous + suffix] = replacement
                return replacement
        return value

    alias(original)
    for element in elements:
        if element['element'] == 'permission':
            alias(element['name'])
        if element['element'] == 'provider' and 'name' in element:
            for authority in element.get('authorities', '').split(';'):
                if authority:
                    if alias(authority) == authority and not authority.startswith(package + '.'):
                        raise ValueError('Unscoped local provider authority: ' + authority)
        if element['element'] in ('action', 'category'):
            alias(element.get('name', ''))
    changes = []
    for element, attributes in manifest.attributes():
        for attr in attributes:
            name, value = attr['name'], attr['value']
            replacement = value
            if element == 'manifest' and name == 'versionCode':
                if attr['type'] not in (0x10, 0x11):
                    raise ValueError('Unexpected versionCode encoding')
                struct.pack_into('<I', attr['chunk'], attr['pos'] + 8, NO_INDEX)
                struct.pack_into('<I', attr['chunk'], attr['pos'] + 16, version_code)
                continue
            if not isinstance(value, str):
                continue
            if element == 'manifest' and name == 'package':
                replacement = package
            elif element == 'original-package' and name == 'name':
                replacement = package
            elif element in ('permission', 'uses-permission', 'uses-permission-sdk-23') and name == 'name':
                replacement = aliases.get(value, value)
            elif attr['namespace'] == ANDROID_NS and name in ('permission', 'readPermission', 'writePermission'):
                replacement = aliases.get(value, value)
            elif attr['namespace'] == ANDROID_NS and name == 'taskAffinity':
                replacement = alias(value)
            elif element == 'provider' and name == 'authorities':
                replacement = ';'.join(aliases.get(item, item) for item in value.split(';'))
            elif element in ('action', 'category') and name == 'name':
                replacement = aliases.get(value, value)
            if replacement != value:
                manifest.replace(attr, replacement)
                changes.append({'element': element, 'attribute': name, 'old': value, 'new': replacement})
    return manifest.encode(), {k: v for k, v in aliases.items() if k != v}, changes
