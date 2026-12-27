// 软件内更新：查 GitHub Releases latest、下载对应平台资产。
// 零第三方依赖，沿用 httpFetch/transportClient 通道（含代理回退）。
import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'api.dart';

const kReleasesPage =
    'https://github.com/pidanmax/HupuHub/releases/latest';
const _kLatestApi =
    'https://api.github.com/repos/pidanmax/HupuHub/releases/latest';

/// 版本比较：处理 v 前缀与数字段（1.0.10 > 1.0.9），返回 >0 表示 a 更新。
int compareVersions(String a, String b) {
  List<int> parse(String v) => v
      .trim()
      .replaceFirst(RegExp(r'^[vV]'), '')
      .split('+')
      .first
      .split('-')
      .first
      .split('.')
      .map((e) => int.tryParse(e.replaceAll(RegExp(r'[^0-9]'), '')) ?? 0)
      .toList();
  final pa = parse(a);
  final pb = parse(b);
  final n = pa.length > pb.length ? pa.length : pb.length;
  for (var idx = 0; idx < n; idx++) {
    final x = idx < pa.length ? pa[idx] : 0;
    final y = idx < pb.length ? pb[idx] : 0;
    if (x != y) return x.compareTo(y);
  }
  return 0;
}

class ReleaseInfo {
  final String version; // 去掉 v 前缀，如 1.0.67
  final String notes;
  final String htmlUrl;
  final Map<String, String> assets; // 文件名 -> 下载地址
  const ReleaseInfo(this.version, this.notes, this.htmlUrl, this.assets);

  bool get isNewer => compareVersions(version, kAppVersion) > 0;

  /// 当前平台对应资产（文件名，下载地址）；无匹配返回 null。
  (String, String)? get platformAsset {
    final patterns = <RegExp>[
      if (Platform.isAndroid) RegExp(r'^HupuHub-Android-v.+\.apk$'),
      if (Platform.isWindows) RegExp(r'^HupuHub-Windows-v.+\.zip$'),
      if (Platform.isMacOS) RegExp(r'^HupuHub-Mac-v.+\.zip$'),
      if (Platform.isIOS) RegExp(r'^HupuHub-iOS-v.+\.ipa$'),
    ];
    for (final p in patterns) {
      for (final e in assets.entries) {
        if (p.hasMatch(e.key)) return (e.key, e.value);
      }
    }
    return null;
  }
}

/// 拉取最新发行版；失败重试 3 次后抛异常（调用方区分失败与无新版）。
Future<ReleaseInfo> fetchLatestRelease() async {
  Object? lastError;
  for (var attempt = 0; attempt < 3; attempt++) {
    try {
      final r = await httpFetch('GET', _kLatestApi, headers: {
        'User-Agent': 'HupuHub/$kAppVersion',
        'Accept': 'application/vnd.github+json',
      }, timeout: const Duration(seconds: 15));
      if (r.status != 200) {
        throw Exception('GitHub 返回 HTTP ${r.status}');
      }
      final root = m(jsonDecode(r.body));
      final tag = s(root['tag_name']);
      if (tag.isEmpty) throw Exception('发行版信息不完整');
      final assets = <String, String>{};
      for (final e in l(root['assets'])) {
        final a = m(e);
        final name = s(a['name']);
        final url = s(a['browser_download_url']);
        if (name.isNotEmpty && url.isNotEmpty) assets[name] = url;
      }
      return ReleaseInfo(
        tag.replaceFirst(RegExp(r'^[vV]'), ''),
        s(root['body']).trim(),
        s(root['html_url']).isEmpty ? kReleasesPage : s(root['html_url']),
        assets,
      );
    } catch (e) {
      lastError = e;
      if (attempt < 2) {
        await Future<void>.delayed(Duration(seconds: 2 * (attempt + 1)));
      }
    }
  }
  throw Exception('检查更新失败：${friendlyError(lastError ?? '网络异常')}');
}

/// 带进度下载到文件；失败重试 1 次。onProgress 收到 0~1（未知总量为 -1）。
Future<File> downloadAsset(
  String url,
  String destPath,
  void Function(double progress) onProgress,
) async {
  Object? lastError;
  for (var attempt = 0; attempt < 2; attempt++) {
    try {
      final client = transportClient();
      final req = await client.getUrl(Uri.parse(url));
      req.headers.set('User-Agent', 'HupuHub/$kAppVersion');
      final resp = await req.close().timeout(const Duration(seconds: 30));
      if (resp.statusCode != 200) {
        await resp.drain<void>();
        throw Exception('下载失败（HTTP ${resp.statusCode}）');
      }
      final total = resp.contentLength;
      final file = File(destPath);
      await file.parent.create(recursive: true);
      final sink = file.openWrite();
      var received = 0;
      await for (final chunk in resp.timeout(const Duration(seconds: 60))) {
        received += chunk.length;
        sink.add(chunk);
        onProgress(total > 0 ? received / total : -1);
      }
      await sink.close();
      client.close();
      if (total > 0 && received != total) {
        throw Exception('下载不完整，请重试');
      }
      return file;
    } catch (e) {
      lastError = e;
      if (attempt == 0) await Future<void>.delayed(const Duration(seconds: 2));
    }
  }
  throw Exception(friendlyError(lastError ?? '下载失败'));
}
