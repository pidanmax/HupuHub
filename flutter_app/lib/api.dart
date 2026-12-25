import 'dart:convert';
import 'dart:io';

const kRed = 0xFFEA0E20;
const _mobileUA =
    'Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/112.0.0.0 Mobile Safari/537.36';
const _appUA =
    'Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 kanqiu/8.2.99';

String s(dynamic v) => v == null ? '' : v.toString();
int i(dynamic v) => v is num ? v.toInt() : int.tryParse(s(v)) ?? 0;
Map<String, dynamic> m(dynamic v) =>
    v is Map ? v.map((k, e) => MapEntry(k.toString(), e)) : {};
List<dynamic> l(dynamic v) => v is List ? v : const [];
String normUrl(String u) {
  if (u.startsWith('//')) return 'https:$u';
  if (u.startsWith('http://')) return 'https://${u.substring(7)}';
  return u;
}

String stripHtml(String h) => h
    .replaceAll(RegExp(r'<br\s*/?>', caseSensitive: false), '\n')
    .replaceAll(RegExp(r'</p>', caseSensitive: false), '\n\n')
    .replaceAll(RegExp(r'<[^>]+>'), '')
    .replaceAll('&nbsp;', ' ')
    .replaceAll('&amp;', '&')
    .replaceAll('&lt;', '<')
    .replaceAll('&gt;', '>')
    .replaceAll('&quot;', '"')
    .trim();

class Post {
  final String tid, title, img, author, time, label;
  final int replies, lights;
  final bool pinned;
  const Post(this.tid, this.title,
      {this.img = '',
      this.author = '',
      this.time = '',
      this.label = '',
      this.replies = 0,
      this.lights = 0,
      this.pinned = false});
}

class MatchItem {
  final String id, statusDesc, competition, date;
  final List<Map<String, String>> sides;
  final String scoreBizType, scoreBizNo, topName, topNum;
  const MatchItem(this.id, this.statusDesc, this.competition, this.date,
      this.sides, this.scoreBizType, this.scoreBizNo, this.topName, this.topNum);
  bool get live =>
      statusDesc.contains('进行') ||
      statusDesc.contains('节') ||
      statusDesc.contains('半场');
}

class Zone {
  final int topicId;
  final String name, logo, count;
  const Zone(this.topicId, this.name, this.logo, this.count);
}

class HupuApi {
  static String cookie = '';
  static final _client = HttpClient()
    ..connectionTimeout = const Duration(seconds: 15);

  static Future<String> get(String url, {bool app = false}) async {
    final req = await _client.getUrl(Uri.parse(url));
    req.headers.set('User-Agent', app ? _appUA : _mobileUA);
    req.headers.set('Accept-Language', 'zh-CN,zh;q=0.9');
    req.headers.set('Referer', 'https://bbs.hupu.com/');
    if (cookie.isNotEmpty) req.headers.set('Cookie', cookie);
    final resp = await req.close().timeout(const Duration(seconds: 20));
    return resp.transform(utf8.decoder).join();
  }

  static Map<String, dynamic> nextData(String html) {
    final match = RegExp(
            r'<script id="__NEXT_DATA__" type="application/json">(.*?)</script>',
            dotAll: true)
        .firstMatch(html);
    if (match == null) return {};
    final root = m(jsonDecode(match.group(1)!));
    return m(m(root['props'])['pageProps']);
  }

  /// 频道资讯（无广告：过滤广告/推广角标与活动卡）
  static Future<List<Post>> news(String tagCode, {int preCount = 0}) async {
    final body = await get(
        'https://games.mobileapi.hupu.com/1/8.2.99/basketballapi/news/v2/newsList?tagCode=$tagCode&preCount=$preCount&pageSize=20',
        app: true);
    final arr = l(m(m(jsonDecode(body))['result'])['data']);
    final out = <Post>[];
    final seen = <String>{};
    for (final e in arr) {
      final o = m(e);
      final linkType = s(o['linkType']).toUpperCase();
      final link = s(o['link']);
      if (linkType == 'AD' || linkType == 'GAME' || linkType == 'CUSTOM') {
        continue;
      }
      if (link.contains('activity-static') || link.contains('minigame')) {
        continue;
      }
      var ad = false;
      for (final b in l(o['badge'])) {
        final n = s(m(b)['name']);
        if (n == '广告' || n == '推广') ad = true;
      }
      if (ad) continue;
      var tid = s(o['tid']);
      if (tid.isEmpty) {
        tid = RegExp(r'(\d{5,})').firstMatch(link)?.group(1) ?? '';
      }
      final title = s(o['title']).trim();
      if (tid.isEmpty || title.isEmpty || !seen.add(tid)) continue;
      out.add(Post(tid, title,
          img: normUrl(s(o['img'])),
          replies: i(o['replies']),
          lights: i(o['lights']),
          time: s(o['publishTime'])));
    }
    return out;
  }

  static Future<List<Post>> homeFeed() async {
    final pp = nextData(await get('https://m.hupu.com'));
    return l(pp['res']).map((e) {
      final o = m(e);
      final imgs = l(o['source']).map((x) => normUrl(s(x))).toList();
      return Post(s(o['tid']), s(o['title']),
          img: imgs.isEmpty ? '' : imgs.first,
          label: s(o['label']),
          replies: i(o['replies']),
          lights: i(o['lights']));
    }).where((p) => p.tid.isNotEmpty && p.title.isNotEmpty).toList();
  }

  static Future<List<Post>> hot() async {
    final pp = nextData(await get('https://m.hupu.com/hot'));
    return l(pp['res']).map((e) {
      final o = m(e);
      return Post(s(o['tid']), s(o['title']),
          label: s(o['tagName']),
          replies: i(o['replies']),
          lights: i(o['lights']));
    }).where((p) => p.title.isNotEmpty).toList();
  }

  static Future<List<Post>> walkingStreet() async {
    final body =
        await get('https://m.hupu.com/api/v2/bbs/walkingStreet/threads');
    final data = m(m(jsonDecode(body))['data']);
    final threads = l(data['threads'] ?? data['list']);
    return threads.map((e) => parseThread(m(e))).whereType<Post>().toList();
  }

  static Post? parseThread(Map<String, dynamic> o) {
    final tid = s(o['tid']);
    final title = s(o['title']).trim();
    if (tid.isEmpty || title.isEmpty) return null;
    var img = '';
    final pics = l(o['picList'] ?? o['pics'] ?? o['images']);
    if (pics.isNotEmpty) {
      img = normUrl(pics.first is Map ? s(m(pics.first)['url']) : s(pics.first));
    }
    if (img.isEmpty) img = normUrl(s(o['img'] ?? o['pic']));
    return Post(tid, title,
        img: img,
        author: s(o['username'] ?? o['userName'] ?? m(o['author'])['puname']),
        time: s(o['time'] ?? o['createdAtFormat']),
        replies: i(o['replies'] ?? o['replyNum']),
        lights: i(o['lights'] ?? o['lightNum']),
        pinned: o['isTop'] == true || s(o['top']) == '1');
  }

  /// 全量赛程（电竞含全部官方场次，只滤讨论室/休赛期）
  static Future<List<(String, List<MatchItem>)>> schedule(String tag) async {
    final body = await get(
        'https://match-api.hupu.com/1/8.2.10/matchallapi/bff/standard/getScheduleListByTagForH5?businessType=common&datasource=navigation&businessId=$tag');
    final result = m(m(jsonDecode(body))['result']);
    final out = <(String, List<MatchItem>)>[];
    for (final d in l(result['dayGameData'])) {
      final day = m(d);
      final dayTime = s(day['dayTime']);
      final matches = <MatchItem>[];
      for (final e in l(day['matchData'])) {
        final o = m(e);
        final comp = s(o['matchIntroduction'] ?? o['matchName']);
        if (comp.startsWith('讨论室') || comp.startsWith('休赛期')) continue;
        if (tag == 'cba' && !comp.toUpperCase().startsWith('CBA')) continue;
        final sides = l(m(o['againstInfo'])['memberInfos']).map((x) {
          final mm = m(x);
          return {
            'name': s(mm['memberName']),
            'logo': normUrl(s(mm['memberLogo'])),
            'score': s(mm['memberBaseScore']),
          };
        }).toList();
        final si = m(o['scoreItemInfo']);
        final key = m(o['scoreItemKey']);
        matches.add(MatchItem(
            s(o['matchId']),
            s(o['matchStatusDesc']),
            comp,
            s(o['matchStartDate']).isEmpty ? dayTime : s(o['matchStartDate']),
            sides,
            s(si['scoreOutBizType']).isEmpty
                ? s(key['outBizType'])
                : s(si['scoreOutBizType']),
            s(si['scoreOutBizNo']).isEmpty
                ? s(key['outBizNo'])
                : s(si['scoreOutBizNo']),
            s(si['name']),
            s(si['scoreNum'])));
      }
      if (matches.isNotEmpty) {
        out.add((s(day['dateBlock']).isEmpty ? dayTime : s(day['dateBlock']),
            matches));
      }
    }
    return out;
  }

  static Future<List<(String, List<Zone>)>> zones() async {
    final pp = nextData(await get('https://m.hupu.com/zone'));
    final out = <(String, List<Zone>)>[];
    for (final e in l(pp['data'])) {
      final o = m(e);
      final topics = l(o['topicList']).map((t) {
        final to = m(t);
        return Zone(i(to['topicId']), s(to['topicName']),
            normUrl(s(to['topicLogo'])), s(to['count']));
      }).where((z) => z.topicId > 0).toList();
      if (topics.isNotEmpty) out.add((s(o['name']), topics));
    }
    return out;
  }

  static Future<(Map<String, String>, List<Post>)> zonePosts(int topicId) async {
    final pp = nextData(await get('https://m.hupu.com/zone/$topicId'));
    final zd = m(pp['zoneData']);
    final info = {
      'name': s(zd['name']),
      'logo': normUrl(s(zd['logo'])),
      'desc': s(zd['desc']),
      'followed': s(zd['followedUserNum']),
      'threads': s(zd['allThreadNum']),
    };
    final threads = l(m(pp['postList'])['topicThreads']);
    return (info, threads.map((e) => parseThread(m(e))).whereType<Post>().toList());
  }

  static Future<List<Post>> search(String q) async {
    final body = await get(
        'https://m.hupu.com/api/v2/search2?keyword=${Uri.encodeQueryComponent(q)}&puid=0&type=posts&topicId=0&page=1');
    final root = m(jsonDecode(body));
    final data = m(root['data']);
    final list = l(data['list'] ?? data['threads'] ?? root['result']);
    final out = <Post>[];
    for (final e in list) {
      final o = m(e);
      final p = parseThread(m(o['data'] ?? o));
      if (p != null) out.add(p);
    }
    return out;
  }

  static Future<List<String>> hotSearches() async {
    final pp = nextData(await get('https://m.hupu.com/search'));
    return l(m(pp['hotInfo'])['list'])
        .map((e) => s(m(e)['name']).trim())
        .where((x) => x.isNotEmpty)
        .toList();
  }

  static Future<Map<String, dynamic>> postDetail(String tid) async {
    final pp = nextData(await get('https://m.hupu.com/bbs/$tid.html'));
    final td = m(m(pp['threadData'])['data']);
    final modules = m(td['modules']);
    final title = s(m(m(modules['title'])['moduleContent'])['title']);
    final content =
        s(m(m(modules['content'])['moduleContent'])['content']);
    final user = m(m(modules['user'])['moduleContent']);
    final repliesData = m(pp['initialRepliesData']);
    List<Map<String, String>> parseComments(dynamic arr) =>
        l(arr).map((e) {
          final o = m(e);
          final u = m(o['user']);
          return {
            'pid': s(o['pid']),
            'user': s(u['username']),
            'avatar': normUrl(s(u['header'])),
            'content': stripHtml(s(o['content'])),
            'lights': s(o['lights'] ?? o['allLightCount']),
            'time': s(u['createDt'] ?? o['createDt']),
          };
        }).where((c) => c['content']!.isNotEmpty).toList();
    final imgs = RegExp(r'<img[^>]+src="([^"]+)"')
        .allMatches(content)
        .map((x) => normUrl(x.group(1)!))
        .toList();
    final links = RegExp(r'href="(https?://[^"]+)"')
        .allMatches(content)
        .map((x) => x.group(1)!)
        .where((u) => !u.contains('hupu.com') && !u.endsWith('.jpg'))
        .toSet()
        .take(5)
        .toList();
    return {
      'title': title,
      'content': stripHtml(content),
      'author': s(user['name']),
      'avatar': normUrl(s(user['header'])),
      'time': s(user['time']),
      'images': imgs,
      'links': links,
      'light': parseComments(repliesData['lightReplies']),
      'replies': parseComments(repliesData['initialReplies']),
    };
  }

  /// 评分树（球员/选手评分条目）
  static Future<List<Map<String, String>>> scoreTree(
      String bizType, String bizNo) async {
    if (bizType.isEmpty || bizNo.isEmpty) return [];
    final body = await get(
        'https://games.mobileapi.hupu.com/1/8.0.99/bplcommentapi/bpl/score_tree?outBizType=$bizType&outBizNo=$bizNo',
        app: true);
    final out = <Map<String, String>>[];
    void walk(dynamic v) {
      if (v is Map) {
        final o = m(v);
        final name = s(o['name']);
        final score = s(o['score'] ?? o['avgScore'] ?? o['scoreNum']);
        if (name.isNotEmpty && score.isNotEmpty && score != '0') {
          out.add({
            'name': name,
            'score': score,
            'logo': normUrl(s(o['logo'] ?? o['img'])),
            'desc': s(o['desc'] ?? o['hotComment']),
          });
        }
        o.values.forEach(walk);
      } else if (v is List) {
        v.forEach(walk);
      }
    }

    walk(jsonDecode(body));
    final seen = <String>{};
    return out.where((e) => seen.add(e['name']!)).take(60).toList();
  }
}
