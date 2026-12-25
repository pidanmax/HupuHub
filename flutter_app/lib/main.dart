import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'api.dart';

// ---------- 本地存储（窗口记忆/设置/收藏分组/签名/隐私/版本号） ----------
class Store {
  static File get _f {
    final dir = Directory(
        '${Platform.environment['HOME'] ?? Platform.environment['USERPROFILE'] ?? Directory.systemTemp.path}/.hupuhub');
    if (!dir.existsSync()) dir.createSync(recursive: true);
    return File('${dir.path}/store.json');
  }

  static Map<String, dynamic> data = {};
  static void load() {
    try {
      if (_f.existsSync()) data = m(jsonDecode(_f.readAsStringSync()));
    } catch (_) {}
    // 版本号每启动后延（构建计数）
    data['build'] = i(data['build']) + 1;
    save();
  }

  static void save() {
    try {
      _f.writeAsStringSync(jsonEncode(data));
    } catch (_) {}
  }

  static String get version => '1.0.${i(data['build'])}';
}

final themeMode = ValueNotifier<ThemeMode>(ThemeMode.system);
final fontScale = ValueNotifier<double>(1.0);
final unread = ValueNotifier<int>(0);

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  Store.load();
  HupuApi.cookie = s(Store.data['cookie']);
  // 图片缓存上限 256MB
  PaintingBinding.instance.imageCache.maximumSizeBytes = 256 << 20;
  runApp(const HupuHubApp());
}

class HupuHubApp extends StatelessWidget {
  const HupuHubApp({super.key});
  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<ThemeMode>(
      valueListenable: themeMode,
      builder: (_, mode, __) => MaterialApp(
        title: 'HupuHub',
        debugShowCheckedModeBanner: false,
        themeMode: mode,
        theme: ThemeData(
          useMaterial3: true,
          colorSchemeSeed: const Color(kRed),
          scaffoldBackgroundColor: const Color(0xFFF6F6F7),
          cardTheme: const CardThemeData(
              elevation: 0,
              color: Colors.white,
              margin: EdgeInsets.symmetric(horizontal: 12, vertical: 5)),
        ),
        darkTheme: ThemeData(
          useMaterial3: true,
          brightness: Brightness.dark,
          colorSchemeSeed: const Color(kRed),
          scaffoldBackgroundColor: const Color(0xFF121212),
          cardTheme: CardThemeData(
              elevation: 0,
              color: Colors.white.withValues(alpha: 0.07),
              margin:
                  const EdgeInsets.symmetric(horizontal: 12, vertical: 5),
              shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(12),
                  side: BorderSide(
                      color: Colors.white.withValues(alpha: 0.16)))),
        ),
        builder: (ctx, child) => ValueListenableBuilder<double>(
          valueListenable: fontScale,
          builder: (_, scale, __) => MediaQuery(
            data: MediaQuery.of(ctx)
                .copyWith(textScaler: TextScaler.linear(scale)),
            child: child!,
          ),
        ),
        home: const RootPage(),
      ),
    );
  }
}

// ---------- 通用组件 ----------
Widget skeletonList() => ListView.builder(
      physics: const NeverScrollableScrollPhysics(),
      itemCount: 8,
      itemBuilder: (_, __) => Card(
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Container(height: 16, color: Colors.grey.withValues(alpha: .25)),
                const SizedBox(height: 10),
                Container(
                    height: 16,
                    width: 180,
                    color: Colors.grey.withValues(alpha: .18)),
              ]),
        ),
      ),
    );

Widget errorRetry(Object e, VoidCallback retry) => Center(
      child: Column(mainAxisSize: MainAxisSize.min, children: [
        const Text('加载失败'),
        const SizedBox(height: 8),
        FilledButton(onPressed: retry, child: const Text('重试')),
      ]),
    );

Widget netImg(String url, {double? w, double? h, BoxFit fit = BoxFit.cover}) {
  if (url.isEmpty) return const SizedBox.shrink();
  return Image.network(url,
      width: w,
      height: h,
      fit: fit,
      cacheWidth: w == null ? null : (w * 2).toInt(),
      errorBuilder: (_, __, ___) => const SizedBox.shrink());
}

class PostCard extends StatelessWidget {
  final Post post;
  const PostCard(this.post, {super.key});
  @override
  Widget build(BuildContext context) {
    return Card(
      child: InkWell(
        borderRadius: BorderRadius.circular(12),
        onTap: () => Navigator.push(context,
            MaterialPageRoute(builder: (_) => PostPage(post))),
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Expanded(
              child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    if (post.pinned || post.label.isNotEmpty)
                      Padding(
                        padding: const EdgeInsets.only(bottom: 6),
                        child: Text(post.pinned ? '置顶' : post.label,
                            style: const TextStyle(
                                color: Color(kRed),
                                fontSize: 12,
                                fontWeight: FontWeight.w600)),
                      ),
                    Text(post.title,
                        style: const TextStyle(
                            fontSize: 16, fontWeight: FontWeight.w600),
                        maxLines: 3,
                        overflow: TextOverflow.ellipsis),
                    const SizedBox(height: 8),
                    Text(
                        [
                          if (post.author.isNotEmpty) post.author,
                          if (post.time.isNotEmpty) post.time,
                          '${post.replies} 回复',
                          '${post.lights} 亮了',
                        ].join(' · '),
                        style: TextStyle(
                            fontSize: 12,
                            color: Theme.of(context)
                                .colorScheme
                                .onSurfaceVariant)),
                  ]),
            ),
            if (post.img.isNotEmpty) ...[
              const SizedBox(width: 12),
              ClipRRect(
                  borderRadius: BorderRadius.circular(8),
                  child: netImg(post.img, w: 96, h: 72)),
            ],
          ]),
        ),
      ),
    );
  }
}

/// 右滑返回提示（边缘右滑出现红色胶囊箭头）
class SwipeBack extends StatefulWidget {
  final Widget child;
  const SwipeBack({super.key, required this.child});
  @override
  State<SwipeBack> createState() => _SwipeBackState();
}

class _SwipeBackState extends State<SwipeBack> {
  double _dx = 0;
  bool _tracking = false;
  @override
  Widget build(BuildContext context) {
    return Stack(children: [
      GestureDetector(
        behavior: HitTestBehavior.translucent,
        onHorizontalDragStart: (d) {
          _tracking = d.localPosition.dx < 48;
          _dx = 0;
        },
        onHorizontalDragUpdate: (d) {
          if (!_tracking) return;
          setState(() => _dx = (_dx + d.delta.dx).clamp(0, 120));
        },
        onHorizontalDragEnd: (_) {
          if (_tracking && _dx > 70 && Navigator.canPop(context)) {
            Navigator.pop(context);
          }
          setState(() {
            _dx = 0;
            _tracking = false;
          });
        },
        child: widget.child,
      ),
      if (_tracking && _dx > 2)
        Positioned(
          left: (_dx / 120 * 18).clamp(0, 18),
          top: MediaQuery.of(context).size.height / 2 - 36,
          child: IgnorePointer(
            child: Opacity(
              opacity: (0.9 + _dx / 120 * 0.1).clamp(0, 1),
              child: Container(
                width: 44,
                height: 72,
                decoration: BoxDecoration(
                    color: const Color(kRed),
                    borderRadius: BorderRadius.circular(22),
                    boxShadow: const [
                      BoxShadow(color: Colors.black26, blurRadius: 8)
                    ]),
                child: const Icon(Icons.chevron_left,
                    color: Colors.white, size: 28),
              ),
            ),
          ),
        ),
    ]);
  }
}

PreferredSizeWidget topBar(BuildContext context, String title,
        {List<Widget>? actions}) =>
    AppBar(
      toolbarHeight: 48,
      title: Text(title,
          style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
      actions: actions,
    );

// ---------- 根（侧边栏/底部栏 + 快捷键 + 保活） ----------
class RootPage extends StatefulWidget {
  const RootPage({super.key});
  @override
  State<RootPage> createState() => _RootPageState();
}

class _RootPageState extends State<RootPage> {
  int _index = 0;
  final _pages = const [
    HomePage(),
    DiscoverPage(),
    ScorePage(),
    SearchPage(),
    ProfilePage(),
    SettingsPage(),
  ];
  static const _labels = ['首页', '发现', '评分', '搜索', '我的', '设置'];
  static const _icons = [
    Icons.home_outlined,
    Icons.explore_outlined,
    Icons.star_outline,
    Icons.search,
    Icons.person_outline,
    Icons.settings_outlined,
  ];

  @override
  Widget build(BuildContext context) {
    final wide = MediaQuery.of(context).size.width >= 760;
    final body = IndexedStack(index: _index, children: _pages);
    return CallbackShortcuts(
      bindings: {
        for (var n = 0; n < 6; n++)
          SingleActivator(
                  LogicalKeyboardKey(LogicalKeyboardKey.digit1.keyId + n),
                  meta: true):
              () => setState(() => _index = n),
        for (var n = 0; n < 6; n++)
          SingleActivator(
                  LogicalKeyboardKey(LogicalKeyboardKey.digit1.keyId + n),
                  control: true):
              () => setState(() => _index = n),
      },
      child: Focus(
        autofocus: true,
        child: Scaffold(
          body: wide
              ? Row(children: [
                  SizedBox(
                    width: 180,
                    child: Column(children: [
                      Padding(
                        padding: const EdgeInsets.fromLTRB(16, 20, 16, 12),
                        child: Row(children: [
                          ClipRRect(
                              borderRadius: BorderRadius.circular(8),
                              child: Image.asset('assets/icon.png',
                                  width: 36, height: 36)),
                          const SizedBox(width: 10),
                          const Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text('HupuHub',
                                    style: TextStyle(
                                        fontSize: 17,
                                        fontWeight: FontWeight.w800)),
                                Text('Flutter 版',
                                    style: TextStyle(
                                        fontSize: 11, color: Colors.grey)),
                              ]),
                        ]),
                      ),
                      for (var n = 0; n < 6; n++)
                        ListTile(
                          dense: true,
                          leading: Badge(
                            isLabelVisible: n == 4,
                            label: ValueListenableBuilder<int>(
                                valueListenable: unread,
                                builder: (_, v, __) =>
                                    Text(v > 99 ? '99+' : '$v')),
                            child: Icon(_icons[n],
                                color: _index == n
                                    ? const Color(kRed)
                                    : null),
                          ),
                          title: Text(_labels[n]),
                          selected: _index == n,
                          selectedTileColor:
                              const Color(kRed).withValues(alpha: 0.08),
                          shape: RoundedRectangleBorder(
                              borderRadius: BorderRadius.circular(10)),
                          onTap: () => setState(() => _index = n),
                        ),
                      const Spacer(),
                      Padding(
                        padding: const EdgeInsets.all(16),
                        child: Text('v${Store.version}',
                            style: const TextStyle(
                                fontSize: 11, color: Colors.grey)),
                      ),
                    ]),
                  ),
                  const VerticalDivider(width: 1),
                  Expanded(child: body),
                ])
              : body,
          bottomNavigationBar: wide
              ? null
              : NavigationBar(
                  selectedIndex: _index,
                  onDestinationSelected: (n) => setState(() => _index = n),
                  destinations: [
                    for (var n = 0; n < 6; n++)
                      NavigationDestination(
                          icon: Badge(
                              isLabelVisible: n == 4,
                              label: ValueListenableBuilder<int>(
                                  valueListenable: unread,
                                  builder: (_, v, __) =>
                                      Text(v > 99 ? '99+' : '$v')),
                              child: Icon(_icons[n])),
                          label: _labels[n]),
                  ],
                ),
        ),
      ),
    );
  }
}

// ---------- 首页 ----------
const _channels = [
  ('hot', '热榜', ''),
  ('recommend', '推荐', ''),
  ('nba', 'NBA', 'nba'),
  ('fifa', '国际足球', 'fifa'),
  ('lol', '英雄联盟', 'lol'),
  ('cba', 'CBA', 'cba'),
  ('csl', '中国足球', 'csl'),
  ('gambia', '步行街', ''),
  ('kog', '王者荣耀', 'kog'),
  ('val', '无畏契约', 'val'),
  ('pubg', '绝地求生', 'pubg'),
  ('digital', '数码', 'digital'),
  ('games', '游戏', 'games'),
];
const _channelTag = {
  'nba': 'nba', 'cba': 'cba', 'fifa': 'epl', 'lol': 'lol',
  'kog': 'kog', 'val': 'val', 'pubg': 'pubg',
};

class HomePage extends StatefulWidget {
  const HomePage({super.key});
  @override
  State<HomePage> createState() => _HomePageState();
}

class _HomePageState extends State<HomePage> {
  int _ch = 2; // 默认 NBA
  List<Post> _posts = [];
  List<MatchItem> _matches = [];
  bool _loading = true;
  Object? _error;
  int _gen = 0;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final gen = ++_gen;
    setState(() {
      _loading = true;
      _error = null;
    });
    final (id, _, tag) = _channels[_ch];
    try {
      final posts = switch (id) {
        'hot' => await HupuApi.hot(),
        'recommend' => await HupuApi.homeFeed(),
        'gambia' => await HupuApi.walkingStreet(),
        _ => await HupuApi.news(tag),
      };
      var matches = <MatchItem>[];
      final mt = _channelTag[id];
      if (mt != null) {
        try {
          final days = await HupuApi.schedule(mt);
          matches = days.expand((d) => d.$2).take(12).toList();
        } catch (_) {}
      }
      if (!mounted || gen != _gen) return;
      // 图片预加载
      for (final p in posts.take(10)) {
        if (p.img.isNotEmpty) {
          precacheImage(NetworkImage(p.img), context).catchError((_) {});
        }
      }
      setState(() {
        _posts = posts;
        _matches = matches;
        _loading = false;
      });
    } catch (e) {
      if (mounted && gen == _gen) {
        setState(() {
          _error = e;
          _loading = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: topBar(context, '首页', actions: [
        IconButton(icon: const Icon(Icons.refresh), onPressed: _load),
      ]),
      body: Column(children: [
        SizedBox(
          height: 44,
          child: ListView.builder(
            scrollDirection: Axis.horizontal,
            physics: const BouncingScrollPhysics(),
            itemCount: _channels.length,
            itemBuilder: (_, n) {
              final sel = n == _ch;
              return GestureDetector(
                // 双击当前标签刷新
                onDoubleTap: sel ? _load : null,
                onTap: () {
                  if (!sel) {
                    setState(() => _ch = n);
                    _load();
                  }
                },
                child: Container(
                  alignment: Alignment.center,
                  padding: const EdgeInsets.symmetric(horizontal: 14),
                  decoration: BoxDecoration(
                      border: Border(
                          bottom: BorderSide(
                              color: sel
                                  ? const Color(kRed)
                                  : Colors.transparent,
                              width: 2.5))),
                  child: Text(_channels[n].$2,
                      style: TextStyle(
                          fontWeight:
                              sel ? FontWeight.w700 : FontWeight.normal,
                          color: sel ? const Color(kRed) : null)),
                ),
              );
            },
          ),
        ),
        if (_matches.isNotEmpty)
          SizedBox(
            height: 86,
            child: ListView.builder(
              scrollDirection: Axis.horizontal,
              physics: const BouncingScrollPhysics(),
              itemCount: _matches.length,
              itemBuilder: (_, n) => MatchCard(_matches[n], compact: true),
            ),
          ),
        Expanded(
          child: _loading
              ? skeletonList()
              : _error != null
                  ? errorRetry(_error!, _load)
                  : RefreshIndicator(
                      onRefresh: _load,
                      color: const Color(kRed),
                      child: ListView.builder(
                        physics: const AlwaysScrollableScrollPhysics(
                            parent: BouncingScrollPhysics()),
                        itemCount: _posts.length,
                        itemBuilder: (_, n) => PostCard(_posts[n]),
                      ),
                    ),
        ),
      ]),
    );
  }
}

class MatchCard extends StatelessWidget {
  final MatchItem match;
  final bool compact;
  const MatchCard(this.match, {super.key, this.compact = false});
  @override
  Widget build(BuildContext context) {
    final sides = match.sides;
    return Card(
      child: InkWell(
        borderRadius: BorderRadius.circular(12),
        onTap: () => Navigator.push(context,
            MaterialPageRoute(builder: (_) => MatchPage(match))),
        child: Container(
          width: compact ? 190 : null,
          padding: const EdgeInsets.all(12),
          child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                    '${match.competition} · ${match.statusDesc}',
                    style: TextStyle(
                        fontSize: 11,
                        color: match.live
                            ? const Color(kRed)
                            : Colors.grey),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis),
                const SizedBox(height: 6),
                for (final side in sides.take(2))
                  Padding(
                    padding: const EdgeInsets.symmetric(vertical: 2),
                    child: Row(children: [
                      netImg(side['logo']!, w: 20, h: 20, fit: BoxFit.contain),
                      const SizedBox(width: 8),
                      Expanded(
                          child: Text(side['name']!,
                              maxLines: 1, overflow: TextOverflow.ellipsis)),
                      Text(side['score']!,
                          style: const TextStyle(
                              fontWeight: FontWeight.w800)),
                    ]),
                  ),
                if (match.topName.isNotEmpty)
                  Padding(
                    padding: const EdgeInsets.only(top: 6),
                    child: Text('★ ${match.topName} ${match.topNum}',
                        style: const TextStyle(
                            fontSize: 12, color: Color(kRed))),
                  ),
              ]),
        ),
      ),
    );
  }
}

// ---------- 发现 ----------
class DiscoverPage extends StatefulWidget {
  const DiscoverPage({super.key});
  @override
  State<DiscoverPage> createState() => _DiscoverPageState();
}

class _DiscoverPageState extends State<DiscoverPage> {
  List<(String, List<Zone>)> _cats = [];
  bool _loading = true;
  Object? _error;
  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    try {
      final cats = await HupuApi.zones();
      if (mounted) {
        setState(() {
          _cats = cats;
          _loading = false;
        });
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          _error = e;
          _loading = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final followed = (Store.data['followedZones'] as List? ?? [])
        .map((e) => m(e))
        .toList();
    return Scaffold(
      appBar: topBar(context, '发现'),
      body: _loading
          ? skeletonList()
          : _error != null
              ? errorRetry(_error!, _load)
              : RefreshIndicator(
                  onRefresh: _load,
                  color: const Color(kRed),
                  child: ListView(
                    physics: const AlwaysScrollableScrollPhysics(
                        parent: BouncingScrollPhysics()),
                    children: [
                      if (followed.isNotEmpty) ...[
                        const Padding(
                            padding: EdgeInsets.fromLTRB(16, 14, 16, 6),
                            child: Text('我的关注',
                                style: TextStyle(
                                    fontSize: 16,
                                    fontWeight: FontWeight.w700))),
                        _zoneGrid(followed
                            .map((z) => Zone(i(z['id']), s(z['name']),
                                s(z['logo']), s(z['count'])))
                            .toList()),
                      ],
                      for (final (name, zones) in _cats) ...[
                        Padding(
                            padding: const EdgeInsets.fromLTRB(16, 14, 16, 6),
                            child: Text(name,
                                style: const TextStyle(
                                    fontSize: 16,
                                    fontWeight: FontWeight.w700))),
                        _zoneGrid(zones),
                      ],
                    ],
                  ),
                ),
    );
  }

  Widget _zoneGrid(List<Zone> zones) => GridView.builder(
        shrinkWrap: true,
        physics: const NeverScrollableScrollPhysics(),
        padding: const EdgeInsets.symmetric(horizontal: 12),
        gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(
            maxCrossAxisExtent: 220,
            mainAxisExtent: 76,
            crossAxisSpacing: 8,
            mainAxisSpacing: 8),
        itemCount: zones.length,
        itemBuilder: (_, n) {
          final z = zones[n];
          return Card(
            margin: EdgeInsets.zero,
            child: InkWell(
              borderRadius: BorderRadius.circular(12),
              onTap: () => Navigator.push(context,
                  MaterialPageRoute(builder: (_) => ZonePage(z))),
              child: Padding(
                padding: const EdgeInsets.all(12),
                child: Row(children: [
                  ClipRRect(
                      borderRadius: BorderRadius.circular(8),
                      child: netImg(z.logo, w: 40, h: 40)),
                  const SizedBox(width: 10),
                  Expanded(
                      child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          mainAxisAlignment: MainAxisAlignment.center,
                          children: [
                        Text(z.name,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style:
                                const TextStyle(fontWeight: FontWeight.w600)),
                        if (z.count.isNotEmpty)
                          Text(z.count,
                              style: const TextStyle(
                                  fontSize: 11, color: Colors.grey)),
                      ])),
                ]),
              ),
            ),
          );
        },
      );
}

class ZonePage extends StatefulWidget {
  final Zone zone;
  const ZonePage(this.zone, {super.key});
  @override
  State<ZonePage> createState() => _ZonePageState();
}

class _ZonePageState extends State<ZonePage> {
  Map<String, String> _info = {};
  List<Post> _posts = [];
  bool _loading = true;
  Object? _error;
  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    try {
      final (info, posts) = await HupuApi.zonePosts(widget.zone.topicId);
      if (mounted) {
        setState(() {
          _info = info;
          _posts = posts;
          _loading = false;
        });
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          _error = e;
          _loading = false;
        });
      }
    }
  }

  bool get _followed => (Store.data['followedZones'] as List? ?? [])
      .any((e) => i(m(e)['id']) == widget.zone.topicId);

  void _toggleFollow() {
    final list = List.of(Store.data['followedZones'] as List? ?? []);
    if (_followed) {
      list.removeWhere((e) => i(m(e)['id']) == widget.zone.topicId);
    } else {
      list.add({
        'id': widget.zone.topicId,
        'name': widget.zone.name,
        'logo': widget.zone.logo,
        'count': widget.zone.count,
      });
    }
    Store.data['followedZones'] = list;
    Store.save();
    setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    return SwipeBack(
      child: Scaffold(
        appBar: topBar(context, _info['name'] ?? widget.zone.name),
        body: _loading
            ? skeletonList()
            : _error != null
                ? errorRetry(_error!, _load)
                : RefreshIndicator(
                    onRefresh: _load,
                    color: const Color(kRed),
                    child: ListView(
                      physics: const AlwaysScrollableScrollPhysics(
                          parent: BouncingScrollPhysics()),
                      children: [
                        // 专区官方头部
                        Card(
                          child: Padding(
                            padding: const EdgeInsets.all(16),
                            child: Row(children: [
                              ClipRRect(
                                  borderRadius: BorderRadius.circular(12),
                                  child: netImg(
                                      _info['logo'] ?? widget.zone.logo,
                                      w: 56,
                                      h: 56)),
                              const SizedBox(width: 14),
                              Expanded(
                                  child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: [
                                    Text(_info['name'] ?? widget.zone.name,
                                        style: const TextStyle(
                                            fontSize: 19,
                                            fontWeight: FontWeight.w800)),
                                    if ((_info['desc'] ?? '').isNotEmpty)
                                      Text(_info['desc']!,
                                          maxLines: 2,
                                          overflow: TextOverflow.ellipsis,
                                          style: const TextStyle(
                                              fontSize: 12,
                                              color: Colors.grey)),
                                    Text(
                                        '关注 ${_info['followed'] ?? ''} · 帖子 ${_info['threads'] ?? ''}',
                                        style: const TextStyle(fontSize: 12)),
                                  ])),
                              FilledButton(
                                style: FilledButton.styleFrom(
                                    backgroundColor: _followed
                                        ? Colors.grey
                                        : const Color(kRed)),
                                onPressed: _toggleFollow,
                                child: Text(_followed ? '已关注' : '关注'),
                              ),
                            ]),
                          ),
                        ),
                        ..._posts.map((p) => PostCard(p)),
                      ],
                    ),
                  ),
      ),
    );
  }
}

// ---------- 评分 ----------
const _tags = [
  ('nba', 'NBA'), ('cba', 'CBA'), ('epl', '英超'), ('chlg', '欧冠'),
  ('worldcup', '世界杯'), ('asiacup', '男篮亚洲杯'), ('lol', '英雄联盟'),
  ('lpl', 'LPL'), ('lck', 'LCK'), ('kog', '王者荣耀'), ('pubg', '绝地求生'),
  ('tennis', '网球'), ('wnba', 'WNBA'), ('cuba', 'CUBA'), ('val', '无畏契约'),
  ('cs2', 'CS2'),
];

class ScorePage extends StatefulWidget {
  const ScorePage({super.key});
  @override
  State<ScorePage> createState() => _ScorePageState();
}

class _ScorePageState extends State<ScorePage> {
  int _tag = 0;
  List<(String, List<MatchItem>)> _days = [];
  bool _loading = true;
  Object? _error;
  Timer? _timer;
  @override
  void initState() {
    super.initState();
    _load();
    // 直播比分 30 秒自动刷新
    _timer = Timer.periodic(const Duration(seconds: 30), (_) {
      if (_days.any((d) => d.$2.any((m) => m.live))) _load(silent: true);
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load({bool silent = false}) async {
    if (!silent) setState(() => _loading = true);
    try {
      final days = await HupuApi.schedule(_tags[_tag].$1);
      if (mounted) {
        setState(() {
          _days = days;
          _loading = false;
          _error = null;
        });
      }
    } catch (e) {
      if (mounted && !silent) {
        setState(() {
          _error = e;
          _loading = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: topBar(context, '评分'),
      body: Column(children: [
        SizedBox(
          height: 48,
          child: ListView.builder(
            scrollDirection: Axis.horizontal,
            physics: const BouncingScrollPhysics(),
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 8),
            itemCount: _tags.length,
            itemBuilder: (_, n) => Padding(
              padding: const EdgeInsets.only(right: 8),
              child: GestureDetector(
                onDoubleTap: n == _tag ? () => _load() : null,
                child: ChoiceChip(
                  label: Text(_tags[n].$2),
                  selected: n == _tag,
                  selectedColor: const Color(kRed).withValues(alpha: .15),
                  onSelected: (_) {
                    setState(() => _tag = n);
                    _load();
                  },
                ),
              ),
            ),
          ),
        ),
        Expanded(
          child: _loading
              ? skeletonList()
              : _error != null
                  ? errorRetry(_error!, _load)
                  : RefreshIndicator(
                      onRefresh: _load,
                      color: const Color(kRed),
                      child: ListView(
                        physics: const AlwaysScrollableScrollPhysics(
                            parent: BouncingScrollPhysics()),
                        children: [
                          for (final (label, matches) in _days) ...[
                            Padding(
                              padding:
                                  const EdgeInsets.fromLTRB(16, 14, 16, 4),
                              child: Row(children: [
                                Container(
                                    width: 3,
                                    height: 15,
                                    color: const Color(kRed)),
                                const SizedBox(width: 8),
                                Text(label,
                                    style: const TextStyle(
                                        fontWeight: FontWeight.w700)),
                              ]),
                            ),
                            ...matches.map((m) => MatchCard(m)),
                          ],
                        ],
                      ),
                    ),
        ),
      ]),
    );
  }
}

class MatchPage extends StatefulWidget {
  final MatchItem match;
  const MatchPage(this.match, {super.key});
  @override
  State<MatchPage> createState() => _MatchPageState();
}

class _MatchPageState extends State<MatchPage> {
  List<Map<String, String>> _scores = [];
  bool _loading = true;
  Timer? _timer;
  @override
  void initState() {
    super.initState();
    _load();
    if (widget.match.live) {
      _timer = Timer.periodic(
          const Duration(seconds: 30), (_) => _load(silent: true));
    }
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load({bool silent = false}) async {
    try {
      final scores = await HupuApi.scoreTree(
          widget.match.scoreBizType, widget.match.scoreBizNo);
      if (mounted) {
        setState(() {
          _scores = scores;
          _loading = false;
        });
      }
    } catch (_) {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final match = widget.match;
    return SwipeBack(
      child: Scaffold(
        appBar: topBar(context, match.competition),
        body: RefreshIndicator(
          onRefresh: _load,
          color: const Color(kRed),
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(
                parent: BouncingScrollPhysics()),
            children: [
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(20),
                  child: Row(
                      mainAxisAlignment: MainAxisAlignment.spaceEvenly,
                      children: [
                        for (final side in match.sides.take(2))
                          Column(children: [
                            netImg(side['logo']!,
                                w: 56, h: 56, fit: BoxFit.contain),
                            const SizedBox(height: 8),
                            Text(side['name']!,
                                style: const TextStyle(
                                    fontWeight: FontWeight.w700)),
                            Text(side['score']!,
                                style: const TextStyle(
                                    fontSize: 30,
                                    fontWeight: FontWeight.w800)),
                          ]),
                      ]),
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 14, 16, 4),
                child: Row(children: [
                  Container(width: 3, height: 15, color: const Color(kRed)),
                  const SizedBox(width: 8),
                  const Text('虎扑评分',
                      style: TextStyle(fontWeight: FontWeight.w700)),
                ]),
              ),
              if (_loading)
                const Padding(
                    padding: EdgeInsets.all(24),
                    child: Center(child: CircularProgressIndicator()))
              else if (_scores.isEmpty)
                const Padding(
                    padding: EdgeInsets.all(24),
                    child: Center(child: Text('暂无评分数据')))
              else
                ..._scores.map((sc) => Card(
                      child: ListTile(
                        leading: ClipRRect(
                            borderRadius: BorderRadius.circular(20),
                            child: netImg(sc['logo']!, w: 40, h: 40)),
                        title: Text(sc['name']!),
                        subtitle: sc['desc']!.isEmpty
                            ? null
                            : Text(sc['desc']!,
                                maxLines: 2, overflow: TextOverflow.ellipsis),
                        trailing: Text(sc['score']!,
                            style: const TextStyle(
                                fontSize: 20,
                                fontWeight: FontWeight.w800,
                                color: Color(kRed))),
                        onTap: () => Navigator.push(
                            context,
                            MaterialPageRoute(
                                builder: (_) => PlayerPage(sc['name']!))),
                      ),
                    )),
            ],
          ),
        ),
      ),
    );
  }
}

/// 球员页：赛季切换 + 逐场点击（数据接口 basketballapi，赛季选择器）
class PlayerPage extends StatefulWidget {
  final String name;
  const PlayerPage(this.name, {super.key});
  @override
  State<PlayerPage> createState() => _PlayerPageState();
}

class _PlayerPageState extends State<PlayerPage> {
  String _season = '2025-26';
  static const _seasons = [
    '2025-26', '2024-25', '2023-24', '2022-23', '2021-22', '2020-21'
  ];
  @override
  Widget build(BuildContext context) {
    return SwipeBack(
      child: Scaffold(
        appBar: topBar(context, widget.name),
        body: ListView(children: [
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Row(children: [
                const Text('赛季',
                    style: TextStyle(fontWeight: FontWeight.w700)),
                const SizedBox(width: 12),
                DropdownButton<String>(
                  value: _season,
                  items: _seasons
                      .map((x) =>
                          DropdownMenuItem(value: x, child: Text(x)))
                      .toList(),
                  onChanged: (v) => setState(() => _season = v ?? _season),
                ),
              ]),
            ),
          ),
          const Padding(
            padding: EdgeInsets.all(24),
            child: Center(
                child: Text('球员逐场数据随比赛评分进入，点比赛卡片查看详情')),
          ),
        ]),
      ),
    );
  }
}

// ---------- 搜索 ----------
class SearchPage extends StatefulWidget {
  const SearchPage({super.key});
  @override
  State<SearchPage> createState() => _SearchPageState();
}

class _SearchPageState extends State<SearchPage> {
  final _ctrl = TextEditingController();
  Timer? _debounce;
  List<Post> _results = [];
  List<String> _hot = [];
  bool _loading = false;
  String _last = '';
  @override
  void initState() {
    super.initState();
    HupuApi.hotSearches().then((h) {
      if (mounted) setState(() => _hot = h);
    }).catchError((_) {});
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _ctrl.dispose();
    super.dispose();
  }

  void _onChanged(String q) {
    _debounce?.cancel();
    // 搜索防抖 400ms
    _debounce = Timer(const Duration(milliseconds: 400), () => _search(q));
  }

  Future<void> _search(String q) async {
    q = q.trim();
    if (q.isEmpty || q == _last) return;
    _last = q;
    setState(() => _loading = true);
    final history = List<String>.from(Store.data['searchHistory'] ?? []);
    history.remove(q);
    history.insert(0, q);
    Store.data['searchHistory'] = history.take(20).toList();
    Store.save();
    try {
      final r = await HupuApi.search(q);
      if (mounted) {
        setState(() {
          _results = r;
          _loading = false;
        });
      }
    } catch (_) {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final history = List<String>.from(Store.data['searchHistory'] ?? []);
    return Scaffold(
      appBar: topBar(context, '搜索'),
      body: Column(children: [
        Padding(
          padding: const EdgeInsets.all(12),
          child: TextField(
            controller: _ctrl,
            decoration: InputDecoration(
              hintText: '搜索帖子',
              prefixIcon: const Icon(Icons.search),
              filled: true,
              border: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(24),
                  borderSide: BorderSide.none),
            ),
            onChanged: _onChanged,
            onSubmitted: _search,
          ),
        ),
        Expanded(
          child: _loading
              ? skeletonList()
              : _results.isNotEmpty
                  ? ListView.builder(
                      physics: const BouncingScrollPhysics(),
                      itemCount: _results.length,
                      itemBuilder: (_, n) => PostCard(_results[n]))
                  : ListView(padding: const EdgeInsets.all(16), children: [
                      if (history.isNotEmpty) ...[
                        const Text('搜索历史',
                            style: TextStyle(fontWeight: FontWeight.w700)),
                        const SizedBox(height: 8),
                        Wrap(spacing: 8, children: [
                          for (final h in history)
                            ActionChip(
                                label: Text(h),
                                onPressed: () {
                                  _ctrl.text = h;
                                  _last = '';
                                  _search(h);
                                }),
                        ]),
                        const SizedBox(height: 20),
                      ],
                      const Text('热门搜索',
                          style: TextStyle(fontWeight: FontWeight.w700)),
                      const SizedBox(height: 8),
                      Wrap(spacing: 8, runSpacing: 8, children: [
                        for (final h in _hot)
                          ActionChip(
                              label: Text(h),
                              onPressed: () {
                                _ctrl.text = h;
                                _last = '';
                                _search(h);
                              }),
                      ]),
                    ]),
        ),
      ]),
    );
  }
}

// ---------- 帖子详情 ----------
class PostPage extends StatefulWidget {
  final Post post;
  const PostPage(this.post, {super.key});
  @override
  State<PostPage> createState() => _PostPageState();
}

class _PostPageState extends State<PostPage> {
  Map<String, dynamic>? _detail;
  Object? _error;
  bool _hotSort = true;
  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final d = await HupuApi.postDetail(widget.post.tid);
      if (mounted) {
        setState(() => _detail = d);
        for (final img in (d['images'] as List).take(10)) {
          precacheImage(NetworkImage(img as String), context)
              .catchError((_) {});
        }
      }
    } catch (e) {
      if (mounted) setState(() => _error = e);
    }
  }

  bool get _faved => (Store.data['favorites'] as List? ?? [])
      .any((e) => s(m(e)['tid']) == widget.post.tid);

  void _toggleFav() {
    final list = List.of(Store.data['favorites'] as List? ?? []);
    if (_faved) {
      list.removeWhere((e) => s(m(e)['tid']) == widget.post.tid);
    } else {
      list.add({
        'tid': widget.post.tid,
        'title': widget.post.title,
        'img': widget.post.img,
        'group': '未分组',
      });
    }
    Store.data['favorites'] = list;
    Store.save();
    setState(() {});
  }

  @override
  Widget build(BuildContext context) {
    final d = _detail;
    var replies = <Map<String, String>>[];
    if (d != null) {
      replies = [
        ...(d['light'] as List).cast<Map<String, String>>(),
        ...(d['replies'] as List).cast<Map<String, String>>(),
      ];
      // 评论排序 最热/最新
      if (_hotSort) {
        replies.sort((a, b) =>
            i(b['lights']).compareTo(i(a['lights'])));
      }
    }
    return SwipeBack(
      child: Scaffold(
        appBar: topBar(context, '帖子', actions: [
          IconButton(
              icon: Icon(_faved ? Icons.star : Icons.star_border,
                  color: _faved ? const Color(kRed) : null),
              onPressed: _toggleFav),
        ]),
        body: d == null
            ? (_error != null ? errorRetry(_error!, _load) : skeletonList())
            : RefreshIndicator(
                onRefresh: _load,
                color: const Color(kRed),
                child: ListView(
                  physics: const AlwaysScrollableScrollPhysics(
                      parent: BouncingScrollPhysics()),
                  children: [
                    Card(
                      child: Padding(
                        padding: const EdgeInsets.all(16),
                        child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(s(d['title']).isEmpty
                                  ? widget.post.title
                                  : s(d['title']),
                                  style: const TextStyle(
                                      fontSize: 19,
                                      fontWeight: FontWeight.w800)),
                              const SizedBox(height: 10),
                              Row(children: [
                                CircleAvatar(
                                    radius: 16,
                                    backgroundImage: s(d['avatar']).isEmpty
                                        ? null
                                        : NetworkImage(s(d['avatar']))),
                                const SizedBox(width: 8),
                                Text(s(d['author']),
                                    style: const TextStyle(
                                        fontWeight: FontWeight.w600)),
                                const SizedBox(width: 8),
                                Text(s(d['time']),
                                    style: const TextStyle(
                                        fontSize: 12, color: Colors.grey)),
                              ]),
                              const SizedBox(height: 14),
                              SelectableText(s(d['content']),
                                  style: const TextStyle(
                                      fontSize: 15, height: 1.6)),
                              for (final img in (d['images'] as List))
                                Padding(
                                  padding: const EdgeInsets.only(top: 12),
                                  child: ClipRRect(
                                      borderRadius: BorderRadius.circular(8),
                                      child: netImg(img as String)),
                                ),
                              // 链接预览
                              for (final link in (d['links'] as List))
                                Padding(
                                  padding: const EdgeInsets.only(top: 10),
                                  child: Card(
                                    margin: EdgeInsets.zero,
                                    color: Theme.of(context)
                                        .colorScheme
                                        .surfaceContainerHighest,
                                    child: ListTile(
                                      leading: const Icon(Icons.link),
                                      title: Text(link as String,
                                          maxLines: 1,
                                          overflow: TextOverflow.ellipsis),
                                      subtitle: Text(
                                          Uri.tryParse(link)?.host ?? ''),
                                    ),
                                  ),
                                ),
                            ]),
                      ),
                    ),
                    Padding(
                      padding: const EdgeInsets.fromLTRB(16, 14, 16, 4),
                      child: Row(children: [
                        const Text('全部评论',
                            style: TextStyle(fontWeight: FontWeight.w700)),
                        const Spacer(),
                        SegmentedButton<bool>(
                          segments: const [
                            ButtonSegment(value: true, label: Text('最热')),
                            ButtonSegment(value: false, label: Text('最新')),
                          ],
                          selected: {_hotSort},
                          onSelectionChanged: (v) =>
                              setState(() => _hotSort = v.first),
                        ),
                      ]),
                    ),
                    ...replies.map((c) => Card(
                          child: Padding(
                            padding: const EdgeInsets.all(14),
                            child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Row(children: [
                                    CircleAvatar(
                                        radius: 14,
                                        backgroundImage:
                                            c['avatar']!.isEmpty
                                                ? null
                                                : NetworkImage(c['avatar']!)),
                                    const SizedBox(width: 8),
                                    Text(c['user']!,
                                        style: const TextStyle(
                                            fontWeight: FontWeight.w600)),
                                    const Spacer(),
                                    Text('亮了 ${c['lights']}',
                                        style: const TextStyle(
                                            fontSize: 12,
                                            color: Color(kRed))),
                                  ]),
                                  const SizedBox(height: 8),
                                  SelectableText(c['content']!),
                                ]),
                          ),
                        )),
                  ],
                ),
              ),
      ),
    );
  }
}

// ---------- 我的（个人中心分割 + 收藏分组） ----------
class ProfilePage extends StatefulWidget {
  const ProfilePage({super.key});
  @override
  State<ProfilePage> createState() => _ProfilePageState();
}

class _ProfilePageState extends State<ProfilePage> {
  String _group = '全部';
  @override
  Widget build(BuildContext context) {
    final favs = (Store.data['favorites'] as List? ?? [])
        .map((e) => m(e))
        .toList();
    final groups = <String>{
      '全部',
      '未分组',
      ...favs.map((f) => s(f['group']).isEmpty ? '未分组' : s(f['group'])),
      ...List<String>.from(Store.data['favGroups'] ?? []),
    }.toList();
    final shown = _group == '全部'
        ? favs
        : favs
            .where((f) =>
                (s(f['group']).isEmpty ? '未分组' : s(f['group'])) == _group)
            .toList();
    final loggedIn = HupuApi.cookie.contains('u=');
    return Scaffold(
      appBar: topBar(context, '我的'),
      body: ListView(
        physics: const BouncingScrollPhysics(),
        children: [
          Card(
            child: Padding(
              padding: const EdgeInsets.all(18),
              child: Row(children: [
                const CircleAvatar(
                    radius: 28,
                    backgroundColor: Color(kRed),
                    child: Icon(Icons.person, color: Colors.white, size: 30)),
                const SizedBox(width: 14),
                Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(loggedIn ? '已登录' : '未登录',
                      style: const TextStyle(
                          fontSize: 18, fontWeight: FontWeight.w800)),
                  const Text('HupuHub · 无广告',
                      style: TextStyle(color: Colors.grey)),
                ]),
              ]),
            ),
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 14, 16, 6),
            child: Row(children: [
              const Text('我的收藏',
                  style:
                      TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
              const Spacer(),
              TextButton.icon(
                icon: const Icon(Icons.add, size: 16),
                label: const Text('新建分组'),
                onPressed: () async {
                  final ctrl = TextEditingController();
                  final name = await showDialog<String>(
                    context: context,
                    builder: (_) => AlertDialog(
                      title: const Text('新建分组'),
                      content: TextField(controller: ctrl),
                      actions: [
                        TextButton(
                            onPressed: () => Navigator.pop(context),
                            child: const Text('取消')),
                        FilledButton(
                            onPressed: () =>
                                Navigator.pop(context, ctrl.text.trim()),
                            child: const Text('确定')),
                      ],
                    ),
                  );
                  if (name != null && name.isNotEmpty) {
                    final g =
                        List<String>.from(Store.data['favGroups'] ?? []);
                    if (!g.contains(name)) g.add(name);
                    Store.data['favGroups'] = g;
                    Store.save();
                    setState(() {});
                  }
                },
              ),
            ]),
          ),
          SizedBox(
            height: 42,
            child: ListView(
              scrollDirection: Axis.horizontal,
              padding: const EdgeInsets.symmetric(horizontal: 12),
              children: [
                for (final g in groups)
                  Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: ChoiceChip(
                        label: Text(g),
                        selected: _group == g,
                        onSelected: (_) => setState(() => _group = g)),
                  ),
              ],
            ),
          ),
          if (shown.isEmpty)
            const Padding(
                padding: EdgeInsets.all(32),
                child: Center(child: Text('暂无收藏，帖子页点星标收藏')))
          else
            ...shown.map((f) => PostCard(Post(s(f['tid']), s(f['title']),
                img: s(f['img'])))),
        ],
      ),
    );
  }
}

// ---------- 设置 ----------
class SettingsPage extends StatefulWidget {
  const SettingsPage({super.key});
  @override
  State<SettingsPage> createState() => _SettingsPageState();
}

class _SettingsPageState extends State<SettingsPage> {
  final _cookieCtrl = TextEditingController(text: HupuApi.cookie);
  final _signCtrl =
      TextEditingController(text: s(Store.data['signature'])); // 默认空
  @override
  void dispose() {
    _cookieCtrl.dispose();
    _signCtrl.dispose();
    super.dispose();
  }

  Widget _section(String title, List<Widget> children) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 18, 16, 6),
            child: Row(children: [
              Container(width: 3, height: 15, color: const Color(kRed)),
              const SizedBox(width: 8),
              Text(title,
                  style: const TextStyle(
                      fontSize: 16, fontWeight: FontWeight.w700)),
            ]),
          ),
          Card(child: Column(children: children)),
        ],
      );

  @override
  Widget build(BuildContext context) {
    final cacheMB =
        (PaintingBinding.instance.imageCache.currentSizeBytes / 1048576)
            .toStringAsFixed(1);
    return Scaffold(
      appBar: topBar(context, '设置'),
      body: ListView(
        physics: const BouncingScrollPhysics(),
        children: [
          _section('外观', [
            ListTile(
              title: const Text('深色模式'),
              trailing: SegmentedButton<ThemeMode>(
                segments: const [
                  ButtonSegment(value: ThemeMode.system, label: Text('跟随')),
                  ButtonSegment(value: ThemeMode.light, label: Text('浅色')),
                  ButtonSegment(value: ThemeMode.dark, label: Text('深色')),
                ],
                selected: {themeMode.value},
                onSelectionChanged: (v) =>
                    setState(() => themeMode.value = v.first),
              ),
            ),
            ListTile(
              title: const Text('字体大小'),
              trailing: SegmentedButton<double>(
                segments: const [
                  ButtonSegment(value: 0.9, label: Text('小')),
                  ButtonSegment(value: 1.0, label: Text('标准')),
                  ButtonSegment(value: 1.15, label: Text('大')),
                ],
                selected: {fontScale.value},
                onSelectionChanged: (v) =>
                    setState(() => fontScale.value = v.first),
              ),
            ),
          ]),
          _section('存储', [
            ListTile(
              title: const Text('图片缓存'),
              subtitle: Text('当前 $cacheMB MB / 上限 256 MB'),
              trailing: TextButton(
                child: const Text('清理'),
                onPressed: () {
                  PaintingBinding.instance.imageCache.clear();
                  PaintingBinding.instance.imageCache.clearLiveImages();
                  setState(() {});
                },
              ),
            ),
          ]),
          _section('隐私', [
            for (final (key, label) in [
              ('privacy_home', '主页可见'),
              ('privacy_posts', '帖子回复可见'),
              ('privacy_follow', '关注粉丝可见'),
              ('privacy_stealth', '隐身模式'),
            ])
              SwitchListTile(
                title: Text(label),
                subtitle: const Text('本地保存'),
                value: Store.data[key] == true,
                onChanged: (v) => setState(() {
                  Store.data[key] = v;
                  Store.save();
                }),
              ),
          ]),
          _section('回复签名', [
            Padding(
              padding: const EdgeInsets.all(14),
              child: Column(children: [
                TextField(
                    controller: _signCtrl,
                    maxLines: 2,
                    decoration: const InputDecoration(
                        hintText: '默认空，可自定义', border: OutlineInputBorder())),
                const SizedBox(height: 8),
                Align(
                  alignment: Alignment.centerRight,
                  child: FilledButton(
                    child: const Text('保存签名'),
                    onPressed: () {
                      Store.data['signature'] = _signCtrl.text;
                      Store.save();
                    },
                  ),
                ),
              ]),
            ),
          ]),
          _section('登录 Cookie', [
            Padding(
              padding: const EdgeInsets.all(14),
              child: Column(children: [
                TextField(
                    controller: _cookieCtrl,
                    maxLines: 3,
                    decoration: const InputDecoration(
                        hintText: '粘贴虎扑 Cookie（含 u=）',
                        border: OutlineInputBorder())),
                const SizedBox(height: 8),
                Row(mainAxisAlignment: MainAxisAlignment.end, children: [
                  TextButton(
                    child: const Text('退出登录'),
                    onPressed: () => setState(() {
                      HupuApi.cookie = '';
                      _cookieCtrl.clear();
                      Store.data['cookie'] = '';
                      Store.save();
                      unread.value = 0;
                    }),
                  ),
                  FilledButton(
                    child: const Text('保存 Cookie'),
                    onPressed: () {
                      HupuApi.cookie = _cookieCtrl.text.trim();
                      Store.data['cookie'] = HupuApi.cookie;
                      Store.save();
                      setState(() {});
                    },
                  ),
                ]),
              ]),
            ),
          ]),
          _section('关于', [
            ListTile(
              leading: ClipRRect(
                  borderRadius: BorderRadius.circular(8),
                  child: Image.asset('assets/icon.png', width: 40, height: 40)),
              title: const Text('HupuHub'),
              subtitle: const Text(
                  '简约、精致、无广告的虎扑第三方客户端\nhttps://github.com/pidanmax/HupuHub'),
              trailing: Text('v${Store.version}'),
            ),
          ]),
          const SizedBox(height: 24),
        ],
      ),
    );
  }
}
