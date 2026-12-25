// 零依赖 MD5 / SHA-1 / HMAC-SHA1（图片上传签名用）
import 'dart:convert';

int _rotl(int x, int n) => ((x << n) | (x >>> (32 - n))) & 0xFFFFFFFF;

List<int> _pad(List<int> data, {required bool littleEndian}) {
  final bitLen = data.length * 8;
  final out = List<int>.from(data)..add(0x80);
  while (out.length % 64 != 56) {
    out.add(0);
  }
  for (var k = 0; k < 8; k++) {
    final shift = littleEndian ? k * 8 : (7 - k) * 8;
    out.add((bitLen >> shift) & 0xFF);
  }
  return out;
}

List<int> md5Bytes(List<int> data) {
  const shifts = [
    7,
    12,
    17,
    22,
    7,
    12,
    17,
    22,
    7,
    12,
    17,
    22,
    7,
    12,
    17,
    22,
    5,
    9,
    14,
    20,
    5,
    9,
    14,
    20,
    5,
    9,
    14,
    20,
    5,
    9,
    14,
    20,
    4,
    11,
    16,
    23,
    4,
    11,
    16,
    23,
    4,
    11,
    16,
    23,
    4,
    11,
    16,
    23,
    6,
    10,
    15,
    21,
    6,
    10,
    15,
    21,
    6,
    10,
    15,
    21,
    6,
    10,
    15,
    21,
  ];
  const table = [
    0xd76aa478,
    0xe8c7b756,
    0x242070db,
    0xc1bdceee,
    0xf57c0faf,
    0x4787c62a,
    0xa8304613,
    0xfd469501,
    0x698098d8,
    0x8b44f7af,
    0xffff5bb1,
    0x895cd7be,
    0x6b901122,
    0xfd987193,
    0xa679438e,
    0x49b40821,
    0xf61e2562,
    0xc040b340,
    0x265e5a51,
    0xe9b6c7aa,
    0xd62f105d,
    0x02441453,
    0xd8a1e681,
    0xe7d3fbc8,
    0x21e1cde6,
    0xc33707d6,
    0xf4d50d87,
    0x455a14ed,
    0xa9e3e905,
    0xfcefa3f8,
    0x676f02d9,
    0x8d2a4c8a,
    0xfffa3942,
    0x8771f681,
    0x6d9d6122,
    0xfde5380c,
    0xa4beea44,
    0x4bdecfa9,
    0xf6bb4b60,
    0xbebfbc70,
    0x289b7ec6,
    0xeaa127fa,
    0xd4ef3085,
    0x04881d05,
    0xd9d4d039,
    0xe6db99e5,
    0x1fa27cf8,
    0xc4ac5665,
    0xf4292244,
    0x432aff97,
    0xab9423a7,
    0xfc93a039,
    0x655b59c3,
    0x8f0ccc92,
    0xffeff47d,
    0x85845dd1,
    0x6fa87e4f,
    0xfe2ce6e0,
    0xa3014314,
    0x4e0811a1,
    0xf7537e82,
    0xbd3af235,
    0x2ad7d2bb,
    0xeb86d391,
  ];
  var a0 = 0x67452301, b0 = 0xEFCDAB89, c0 = 0x98BADCFE, d0 = 0x10325476;
  final msg = _pad(data, littleEndian: true);
  for (var chunk = 0; chunk < msg.length; chunk += 64) {
    final words = List<int>.generate(16, (k) {
      final o = chunk + k * 4;
      return msg[o] |
          (msg[o + 1] << 8) |
          (msg[o + 2] << 16) |
          (msg[o + 3] << 24);
    });
    var a = a0, b = b0, c = c0, d = d0;
    for (var k = 0; k < 64; k++) {
      int f, g;
      if (k < 16) {
        f = (b & c) | (~b & d);
        g = k;
      } else if (k < 32) {
        f = (d & b) | (~d & c);
        g = (5 * k + 1) % 16;
      } else if (k < 48) {
        f = b ^ c ^ d;
        g = (3 * k + 5) % 16;
      } else {
        f = c ^ (b | ~d);
        g = (7 * k) % 16;
      }
      f = (f + a + table[k] + words[g]) & 0xFFFFFFFF;
      a = d;
      d = c;
      c = b;
      b = (b + _rotl(f, shifts[k])) & 0xFFFFFFFF;
    }
    a0 = (a0 + a) & 0xFFFFFFFF;
    b0 = (b0 + b) & 0xFFFFFFFF;
    c0 = (c0 + c) & 0xFFFFFFFF;
    d0 = (d0 + d) & 0xFFFFFFFF;
  }
  final out = <int>[];
  for (final v in [a0, b0, c0, d0]) {
    for (var k = 0; k < 4; k++) {
      out.add((v >> (k * 8)) & 0xFF);
    }
  }
  return out;
}

List<int> sha1Bytes(List<int> data) {
  var h0 = 0x67452301, h1 = 0xEFCDAB89, h2 = 0x98BADCFE;
  var h3 = 0x10325476, h4 = 0xC3D2E1F0;
  final msg = _pad(data, littleEndian: false);
  for (var chunk = 0; chunk < msg.length; chunk += 64) {
    final w = List<int>.filled(80, 0);
    for (var k = 0; k < 16; k++) {
      final o = chunk + k * 4;
      w[k] =
          (msg[o] << 24) | (msg[o + 1] << 16) | (msg[o + 2] << 8) | msg[o + 3];
    }
    for (var k = 16; k < 80; k++) {
      w[k] = _rotl(w[k - 3] ^ w[k - 8] ^ w[k - 14] ^ w[k - 16], 1);
    }
    var a = h0, b = h1, c = h2, d = h3, e = h4;
    for (var k = 0; k < 80; k++) {
      int f, kk;
      if (k < 20) {
        f = (b & c) | (~b & d);
        kk = 0x5A827999;
      } else if (k < 40) {
        f = b ^ c ^ d;
        kk = 0x6ED9EBA1;
      } else if (k < 60) {
        f = (b & c) | (b & d) | (c & d);
        kk = 0x8F1BBCDC;
      } else {
        f = b ^ c ^ d;
        kk = 0xCA62C1D6;
      }
      final tmp = (_rotl(a, 5) + f + e + kk + w[k]) & 0xFFFFFFFF;
      e = d;
      d = c;
      c = _rotl(b, 30);
      b = a;
      a = tmp;
    }
    h0 = (h0 + a) & 0xFFFFFFFF;
    h1 = (h1 + b) & 0xFFFFFFFF;
    h2 = (h2 + c) & 0xFFFFFFFF;
    h3 = (h3 + d) & 0xFFFFFFFF;
    h4 = (h4 + e) & 0xFFFFFFFF;
  }
  final out = <int>[];
  for (final v in [h0, h1, h2, h3, h4]) {
    for (var k = 3; k >= 0; k--) {
      out.add((v >> (k * 8)) & 0xFF);
    }
  }
  return out;
}

List<int> hmacSha1(List<int> key, List<int> data) {
  var k = key.length > 64 ? sha1Bytes(key) : List<int>.from(key);
  while (k.length < 64) {
    k.add(0);
  }
  final ipad = k.map((b) => b ^ 0x36).toList();
  final opad = k.map((b) => b ^ 0x5C).toList();
  return sha1Bytes([
    ...opad,
    ...sha1Bytes([...ipad, ...data]),
  ]);
}

String md5Hex(List<int> data) =>
    md5Bytes(data).map((b) => b.toRadixString(16).padLeft(2, '0')).join();

String hmacSha1Base64(String key, String data) =>
    base64Encode(hmacSha1(utf8.encode(key), utf8.encode(data)));
