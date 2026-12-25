import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:ui';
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
final bottomStyle = ValueNotifier<String>('frosted'); // frosted 磨砂 / liquid 液态

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  Store.load();
  bottomStyle.value = s(Store.data['bottomStyle']).isEmpty
      ? 'frosted'
      : s(Store.data['bottomStyle']);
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
          brightness: Brightness.light,
          colorScheme: const ColorScheme.light(
            primary: Color(kRed),
            onPrimary: Colors.white,
            surface: Colors.white,
            onSurface: Color(0xFF191919),
            onSurfaceVariant: Color(0xFF8A8F98),
            outline: Color(0xFFE9EAED),
            surfaceContainerHighest: Color(0xFFF0F1F3),
          ),
          scaffoldBackgroundColor: const Color(0xFFF4F5F7),
          dividerColor: const Color(0xFFE9EAED),
          appBarTheme: const AppBarTheme(
            backgroundColor: Colors.white,
            foregroundColor: Color(0xFF191919),
            surfaceTintColor: Colors.transparent,
            elevation: 0,
            scrolledUnderElevation: 0,
            centerTitle: false,
            titleSpacing: 16,
            shape: Border(
                bottom: BorderSide(color: Color(0xFFE9EAED), width: 0.5)),
          ),
          chipTheme: ChipThemeData(
            backgroundColor: const Color(0xFFF0F1F3),
            selectedColor: const Color(kRed),
            side: BorderSide.none,
            shape: RoundedRectangleBorder(
                borderRadius: BorderRadius.circular(15)),
            labelStyle: const TextStyle(
                fontSize: 13,
                fontWeight: FontWeight.w500,
                color: Color(0xFF33373D)),
            secondaryLabelStyle: const TextStyle(
                fontSize: 13,
                fontWeight: FontWeight.w600,
                color: Colors.white),
            checkmarkColor: Colors.white,
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
          ),
          listTileTheme: const ListTileThemeData(
              contentPadding: EdgeInsets.symmetric(horizontal: 16, vertical: 2),
              titleTextStyle: TextStyle(
                  fontSize: 15,
                  color: Color(0xFF191919),
                  fontWeight: FontWeight.w500),
              subtitleTextStyle:
                  TextStyle(fontSize: 12, color: Color(0xFF8A8F98))),
          segmentedButtonTheme: SegmentedButtonThemeData(
            style: ButtonStyle(
              visualDensity: VisualDensity.compact,
              textStyle: WidgetStateProperty.all(
                  const TextStyle(fontSize: 13, fontWeight: FontWeight.w600)),
              side: WidgetStateProperty.all(
                  const BorderSide(color: Color(0xFFE0E1E5))),
              backgroundColor: WidgetStateProperty.resolveWith((states) =>
                  states.contains(WidgetState.selected)
                      ? const Color(kRed)
                      : Colors.white),
              foregroundColor: WidgetStateProperty.resolveWith((states) =>
                  states.contains(WidgetState.selected)
                      ? Colors.white
                      : const Color(0xFF33373D)),
            ),
          ),
          inputDecorationTheme: InputDecorationTheme(
            filled: true,
            fillColor: const Color(0xFFF0F1F3),
            hintStyle: const TextStyle(color: Color(0xFF757B85), fontSize: 14),
            contentPadding:
                const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
            border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(8),
                borderSide: BorderSide.none),
            enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(8),
                borderSide: BorderSide.none),
            focusedBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(8),
                borderSide: const BorderSide(color: Color(kRed), width: 1)),
          ),
          cardTheme: CardThemeData(
              elevation: 0,
              color: Colors.white,
              surfaceTintColor: Colors.transparent,
              margin: const EdgeInsets.fromLTRB(12, 4, 12, 4),
              shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(8),
                  side: const BorderSide(color: Color(0xFFEDEEF0), width: 0.5))),
        ),
        darkTheme: ThemeData(
          useMaterial3: true,
          brightness: Brightness.dark,
          colorScheme: const ColorScheme.dark(
            primary: Color(kRed),
            onPrimary: Colors.white,
            surface: Color(0xFF1C1C1E),
            onSurface: Color(0xFFF2F2F2),
            onSurfaceVariant: Color(0xFF9A9AA0),
            outline: Color(0xFF333338),
            surfaceContainerHighest: Color(0xFF2A2A2E),
          ),
          scaffoldBackgroundColor: const Color(0xFF121212),
          dividerColor: const Color(0xFF2C2C30),
          appBarTheme: const AppBarTheme(
            backgroundColor: Color(0xFF1C1C1E),
            foregroundColor: Color(0xFFF2F2F2),
            surfaceTintColor: Colors.transparent,
            elevation: 0,
            scrolledUnderElevation: 0,
            centerTitle: false,
            titleSpacing: 16,
            shape: Border(
                bottom: BorderSide(color: Color(0xFF2C2C30), width: 0.5)),
          ),
          chipTheme: ChipThemeData(
            backgroundColor: const Color(0xFF2A2A2E),
            selectedColor: const Color(kRed),
            side: BorderSide.none,
            shape: RoundedRectangleBorder(
                borderRadius: BorderRadius.circular(15)),
            labelStyle: const TextStyle(
                fontSize: 13,
                fontWeight: FontWeight.w500,
                color: Color(0xFF33373D)),
            secondaryLabelStyle: const TextStyle(
                fontSize: 13,
                fontWeight: FontWeight.w600,
                color: Colors.white),
            checkmarkColor: Colors.white,
          ),
          listTileTheme: const ListTileThemeData(
              contentPadding: EdgeInsets.symmetric(horizontal: 16, vertical: 2),
              titleTextStyle: TextStyle(
                  fontSize: 15,
                  color: Color(0xFFF2F2F2),
                  fontWeight: FontWeight.w500),
              subtitleTextStyle:
                  TextStyle(fontSize: 12, color: Color(0xFF9A9AA0))),
          inputDecorationTheme: InputDecorationTheme(
            filled: true,
            fillColor: const Color(0xFF2A2A2E),
            hintStyle: const TextStyle(color: Color(0xFF8E8E96), fontSize: 14),
            contentPadding:
                const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
            border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(8),
                borderSide: BorderSide.none),
            enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(8),
                borderSide: BorderSide.none),
            focusedBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(8),
                borderSide: const BorderSide(color: Color(kRed), width: 1)),
          ),
          cardTheme: CardThemeData(
              elevation: 0,
              color: const Color(0xFF1E1E20),
              surfaceTintColor: Colors.transparent,
              margin: const EdgeInsets.fromLTRB(12, 4, 12, 4),
              shape: RoundedRectangleBorder(
                  borderRadius: BorderRadius.circular(8),
                  side: const BorderSide(color: Color(0xFF2E2E33), width: 0.5))),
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
      padding: const EdgeInsets.only(top: 6),
      itemCount: 8,
      itemBuilder: (_, __) => Card(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Expanded(
              child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Container(
                        height: 15,
                        decoration: BoxDecoration(
                            color: Colors.grey.withValues(alpha: .22),
                            borderRadius: BorderRadius.circular(3))),
                    const SizedBox(height: 9),
                    Container(
                        height: 15,
                        width: 170,
                        decoration: BoxDecoration(
                            color: Colors.grey.withValues(alpha: .16),
                            borderRadius: BorderRadius.circular(3))),
                    const SizedBox(height: 14),
                    Container(
                        height: 11,
                        width: 120,
                        decoration: BoxDecoration(
                            color: Colors.grey.withValues(alpha: .14),
                            borderRadius: BorderRadius.circular(3))),
                  ]),
            ),
            const SizedBox(width: 14),
            Container(
                width: 108,
                height: 80,
                decoration: BoxDecoration(
                    color: Colors.grey.withValues(alpha: .16),
                    borderRadius: BorderRadius.circular(6))),
          ]),
        ),
      ),
    );

Widget errorRetry(Object e, VoidCallback retry) => Center(
      child: Column(mainAxisSize: MainAxisSize.min, children: [
        const Icon(Icons.wifi_off_outlined, size: 40, color: Color(0xFFB8BCC4)),
        const SizedBox(height: 10),
        const Text('加载失败，请检查网络', style: TextStyle(color: Color(0xFF8A8F98))),
        const SizedBox(height: 8),
        FilledButton(onPressed: retry, child: const Text('重试')),
      ]),
    );

Widget netImg(String url, {double? w, double? h, BoxFit fit = BoxFit.cover}) {
  Widget placeholder() => Container(
        width: w,
        height: h,
        color: const Color(0xFFF0F1F3),
        alignment: Alignment.center,
        child: (w != null && w >= 36)
            ? const Icon(Icons.image_outlined,
                size: 20, color: Color(0xFFC3C7CE))
            : null,
      );
  if (url.isEmpty) return (w == null && h == null) ? const SizedBox.shrink() : placeholder();
  return Image.network(url,
      width: w,
      height: h,
      fit: fit,
      cacheWidth: w == null ? null : (w * 2).toInt(),
      loadingBuilder: (_, child, progress) =>
          progress == null ? child : placeholder(),
      errorBuilder: (_, __, ___) => placeholder());
}

/// 官方频道/分区标签栏：白底、黑字、选中红字加粗 + 红色短下划线
Widget officialTabs({
  required List<String> labels,
  required int selected,
  required ValueChanged<int> onTap,
  VoidCallback? onDoubleTapSelected,
  bool expand = false,
}) {
  Widget tab(int n) {
    final sel = n == selected;
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onDoubleTap: sel ? onDoubleTapSelected : null,
      onTap: () => onTap(n),
      child: Container(
        alignment: Alignment.center,
        padding: EdgeInsets.symmetric(horizontal: expand ? 4 : 15),
        child: Column(mainAxisAlignment: MainAxisAlignment.end, children: [
          Text(labels[n],
              maxLines: 1,
              style: TextStyle(
                  fontSize: sel ? 16 : 15,
                  height: 1.2,
                  fontWeight: sel ? FontWeight.w700 : FontWeight.w400,
                  color: sel ? const Color(kRed) : null)),
          const SizedBox(height: 7),
          Container(
              width: sel ? 22 : 0,
              height: 3,
              decoration: BoxDecoration(
                  color: const Color(kRed),
                  borderRadius: BorderRadius.circular(2))),
          const SizedBox(height: 4),
        ]),
      ),
    );
  }

  return Builder(builder: (context) {
    final dark = Theme.of(context).brightness == Brightness.dark;
    return Container(
      height: 42,
      decoration: BoxDecoration(
        color: dark ? const Color(0xFF1C1C1E) : Colors.white,
        border: Border(
            bottom: BorderSide(
                color: dark
                    ? const Color(0xFF2C2C30)
                    : const Color(0xFFE9EAED),
                width: 0.5)),
      ),
      child: expand
          ? Row(children: [
              for (var n = 0; n < labels.length; n++) Expanded(child: tab(n))
            ])
          : ListView.builder(
              scrollDirection: Axis.horizontal,
              physics: const BouncingScrollPhysics(),
              padding: const EdgeInsets.symmetric(horizontal: 6),
              itemCount: labels.length,
              itemBuilder: (_, n) => tab(n),
            ),
    );
  });
}

/// 官方小徽标（置顶/精华/首发等）
Widget officialBadge(String text) => Container(
      padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1),
      decoration: BoxDecoration(
          color: const Color(kRed).withValues(alpha: .09),
          borderRadius: BorderRadius.circular(3)),
      child: Text(text,
          style: const TextStyle(
              fontSize: 11,
              height: 1.25,
              color: Color(kRed),
              fontWeight: FontWeight.w600)),
    );

class PostCard extends StatelessWidget {
  final Post post;
  const PostCard(this.post, {super.key});
  @override
  Widget build(BuildContext context) {
    final meta = <String>[
      if (post.author.isNotEmpty) post.author,
      if (post.time.isNotEmpty) post.time,
    ];
    return Card(
      child: InkWell(
        borderRadius: BorderRadius.circular(8),
        onTap: () => Navigator.push(context,
            MaterialPageRoute(builder: (_) => PostPage(post))),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 13, 16, 12),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Expanded(
              child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    if (post.pinned || post.label.isNotEmpty) ...[
                      officialBadge(post.pinned ? '置顶' : post.label),
                      const SizedBox(height: 6),
                    ],
                    Text(post.title,
                        style: const TextStyle(
                            fontSize: 16.5,
                            height: 1.38,
                            fontWeight: FontWeight.w600),
                        maxLines: 3,
                        overflow: TextOverflow.ellipsis),
                    const SizedBox(height: 9),
                    Row(children: [
                      if (meta.isNotEmpty)
                        Flexible(
                          child: Text(meta.join('  '),
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(
                                  fontSize: 12, color: Color(0xFF757B85))),
                        ),
                      const Spacer(),
                      const Icon(Icons.mode_comment_outlined,
                          size: 13, color: Color(0xFF8A9099)),
                      const SizedBox(width: 3),
                      Text('${post.replies}',
                          style: const TextStyle(
                              fontSize: 12, color: Color(0xFF757B85))),
                      const SizedBox(width: 12),
                      const Icon(Icons.thumb_up_outlined,
                          size: 13, color: Color(0xFF8A9099)),
                      const SizedBox(width: 3),
                      Text('${post.lights}',
                          style: const TextStyle(
                              fontSize: 12, color: Color(0xFF757B85))),
                    ]),
                  ]),
            ),
            if (post.img.isNotEmpty) ...[
              const SizedBox(width: 14),
              ClipRRect(
                  borderRadius: BorderRadius.circular(6),
                  child: netImg(post.img, w: 108, h: 80)),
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
      toolbarHeight: 46,
      title: Text(title,
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
          style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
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
  static const _iconsOn = [
    Icons.home,
    Icons.explore,
    Icons.star,
    Icons.search,
    Icons.person,
    Icons.settings,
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
                                        fontSize: 11, color: Color(0xFF757B85))),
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
                                fontSize: 11, color: Color(0xFF757B85))),
                      ),
                    ]),
                  ),
                  const VerticalDivider(width: 1),
                  Expanded(child: body),
                ])
              : body,
          extendBody: !wide,
          bottomNavigationBar: wide
              ? null
              : ValueListenableBuilder<String>(
                  valueListenable: bottomStyle,
                  builder: (_, style, __) => SafeArea(
                  top: false,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
                    child: ClipRRect(
                      borderRadius: BorderRadius.circular(28),
                      child: BackdropFilter(
                        filter: ImageFilter.blur(
                            sigmaX: style == 'liquid' ? 28 : 18,
                            sigmaY: style == 'liquid' ? 28 : 18),
                        child: Container(
                          height: 64,
                          decoration: BoxDecoration(
                            color: style == 'liquid'
                                ? null
                                : (Theme.of(context).brightness ==
                                            Brightness.dark
                                        ? Colors.black
                                        : Colors.white)
                                    .withValues(alpha: 0.82),
                            borderRadius: BorderRadius.circular(28),
                            border: Border.all(
                                color: Colors.white.withValues(
                                    alpha: style == 'liquid' ? 0.65 : 0.35),
                                width: style == 'liquid' ? 1.2 : 1),
                            gradient: style == 'liquid'
                                ? LinearGradient(
                                    begin: Alignment.topLeft,
                                    end: Alignment.bottomRight,
                                    colors: [
                                      Colors.white.withValues(alpha: 0.35),
                                      Colors.white.withValues(alpha: 0.05),
                                      const Color(kRed)
                                          .withValues(alpha: 0.08),
                                    ],
                                  )
                                : null,
                            boxShadow: const [
                              BoxShadow(
                                  color: Colors.black26,
                                  blurRadius: 16,
                                  offset: Offset(0, 6))
                            ],
                          ),
                          child: LayoutBuilder(
                            builder: (context, constraints) {
                              void pick(double dx) {
                                final n = (dx /
                                        (constraints.maxWidth / 6))
                                    .floor()
                                    .clamp(0, 5);
                                if (n != _index) {
                                  HapticFeedback.selectionClick();
                                  setState(() => _index = n);
                                }
                              }

                              return GestureDetector(
                                behavior: HitTestBehavior.opaque,
                                onLongPressStart: (d) =>
                                    pick(d.localPosition.dx),
                                onLongPressMoveUpdate: (d) =>
                                    pick(d.localPosition.dx),
                                onHorizontalDragUpdate: (d) =>
                                    pick(d.localPosition.dx),
                                child: Row(
                                  mainAxisAlignment:
                                      MainAxisAlignment.spaceAround,
                            children: [
                              for (var n = 0; n < 6; n++)
                                Expanded(
                                  child: InkWell(
                                    borderRadius: BorderRadius.circular(24),
                                    onTap: () =>
                                        setState(() => _index = n),
                                    child: Column(
                                      mainAxisAlignment:
                                          MainAxisAlignment.center,
                                      children: [
                                        Badge(
                                          isLabelVisible: n == 4,
                                          label:
                                              ValueListenableBuilder<int>(
                                                  valueListenable: unread,
                                                  builder: (_, v, __) => Text(
                                                      v > 99 ? '99+' : '$v')),
                                          child: Icon(_index == n ? _iconsOn[n] : _icons[n],
                                              size: 23,
                                              color: _index == n
                                                  ? const Color(kRed)
                                                  : Theme.of(context)
                                                      .colorScheme
                                                      .onSurfaceVariant),
                                        ),
                                        const SizedBox(height: 2),
                                        Text(_labels[n],
                                            style: TextStyle(
                                                fontSize: 11,
                                                fontWeight: _index == n
                                                    ? FontWeight.w700
                                                    : FontWeight.w400,
                                                color: _index == n
                                                    ? const Color(kRed)
                                                    : Theme.of(context)
                                                        .colorScheme
                                                        .onSurfaceVariant)),
                                      ],
                                    ),
                                  ),
                                ),
                                  ],
                                ),
                              );
                            },
                          ),
                        ),
                      ),
                    ),
                  ),
                ),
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
  bool _loadingMore = false;
  bool _hasMore = true;
  int _preCount = 0;
  String _cursor = '';
  Object? _error;
  int _gen = 0;
  final _scroll = ScrollController();

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<List<Post>> _fetchPage(String id, String tag, int preCount) async {
    switch (id) {
      case 'hot':
        return preCount == 0 ? HupuApi.hot() : HupuApi.news('nba', preCount: preCount);
      case 'recommend':
        return preCount == 0
            ? HupuApi.homeFeed()
            : HupuApi.news('recommend', preCount: preCount);
      case 'gambia':
        final (posts, cursor) =
            await HupuApi.walkingStreet(cursor: preCount == 0 ? '' : _cursor);
        _cursor = cursor;
        return posts;
      default:
        return HupuApi.news(tag, preCount: preCount);
    }
  }

  Future<void> _loadMore() async {
    if (_loading || _loadingMore || !_hasMore) return;
    setState(() => _loadingMore = true);
    final gen = _gen;
    final (id, _, tag) = _channels[_ch];
    try {
      final next = _preCount + 20;
      final more = await _fetchPage(id, tag, next);
      if (!mounted || gen != _gen) return;
      final seen = _posts.map((e) => e.tid).toSet();
      final fresh = more.where((e) => seen.add(e.tid)).toList();
      setState(() {
        _posts = [..._posts, ...fresh];
        _preCount = next;
        _hasMore = more.length >= 6;
        _loadingMore = false;
      });
      for (final post in fresh.take(10)) {
        if (post.img.isNotEmpty) {
          precacheImage(NetworkImage(post.img), context).catchError((_) {});
        }
      }
    } catch (_) {
      if (mounted) setState(() => _loadingMore = false);
    }
  }

  Future<void> _load() async {
    final gen = ++_gen;
    setState(() {
      _loading = true;
      _error = null;
      _preCount = 0;
      _cursor = '';
      _hasMore = true;
    });
    final (id, _, tag) = _channels[_ch];
    try {
      final posts = await _fetchPage(id, tag, 0);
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
        IconButton(
            icon: const Icon(Icons.search),
            onPressed: () => Navigator.push(context,
                MaterialPageRoute(builder: (_) => const SearchPage()))),
        IconButton(icon: const Icon(Icons.refresh), onPressed: _load),
      ]),
      body: Column(children: [
        officialTabs(
          labels: _channels.map((c) => c.$2).toList(),
          selected: _ch,
          onDoubleTapSelected: _load,
          onTap: (n) {
            if (n != _ch) {
              setState(() => _ch = n);
              _load();
            }
          },
        ),
        if (_matches.isNotEmpty)
          Container(
            color: Theme.of(context).brightness == Brightness.dark
                ? const Color(0xFF1C1C1E)
                : Colors.white,
            padding: const EdgeInsets.only(top: 6, bottom: 2),
            child: SizedBox(
              height: 84,
              child: ListView.builder(
                scrollDirection: Axis.horizontal,
                physics: const BouncingScrollPhysics(),
                padding: const EdgeInsets.symmetric(horizontal: 8),
                itemCount: _matches.length,
                itemBuilder: (_, n) => MatchCard(_matches[n], compact: true),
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
                      child: NotificationListener<ScrollNotification>(
                        onNotification: (n) {
                          if (n.metrics.pixels >
                              n.metrics.maxScrollExtent - 600) {
                            _loadMore();
                          }
                          return false;
                        },
                        child: ListView.builder(
                          controller: _scroll,
                          physics: const AlwaysScrollableScrollPhysics(
                              parent: BouncingScrollPhysics()),
                          padding: const EdgeInsets.only(bottom: 96),
                          itemCount: _posts.length + 1,
                          itemBuilder: (_, n) => n == _posts.length
                              ? Padding(
                                  padding: const EdgeInsets.all(20),
                                  child: Center(
                                      child: _loadingMore
                                          ? const CircularProgressIndicator()
                                          : Text(_hasMore
                                              ? '上滑加载更多'
                                              : '没有更多了')),
                                )
                              : PostCard(_posts[n]),
                        ),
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
    final scores = sides
        .take(2)
        .map((e) => int.tryParse(e['score'] ?? '') ?? -1)
        .toList();
    Widget sideRow(int idx) {
      final side = sides[idx];
      final win = scores.length == 2 &&
          scores[idx] > scores[1 - idx] &&
          scores[idx] >= 0;
      return Padding(
        padding: const EdgeInsets.symmetric(vertical: 2.5),
        child: Row(children: [
          ClipRRect(
              borderRadius: BorderRadius.circular(4),
              child: netImg(side['logo']!, w: 22, h: 22, fit: BoxFit.contain)),
          const SizedBox(width: 8),
          Expanded(
              child: Text(side['name']!,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                      fontSize: compact ? 13.5 : 15,
                      fontWeight: win ? FontWeight.w700 : FontWeight.w500))),
          if (!compact &&
              (side['seriesScore'] ?? '').isNotEmpty &&
              side['seriesScore'] != '0')
            Padding(
              padding: const EdgeInsets.only(right: 8),
              child: Text('系列赛 ${side['seriesScore']}',
                  style: const TextStyle(
                      fontSize: 11, color: Color(0xFF757B85))),
            ),
          SizedBox(
            width: compact ? 34 : null,
            child: Text(side['score']!,
                textAlign: TextAlign.end,
                maxLines: 1,
                style: TextStyle(
                    fontSize: compact ? 15 : 17,
                  fontWeight: FontWeight.w800,
                    color: win ? const Color(kRed) : null)),
          ),
        ]),
      );
    }

    return Card(
      margin: compact
          ? const EdgeInsets.fromLTRB(4, 0, 4, 6)
          : const EdgeInsets.fromLTRB(12, 4, 12, 4),
      child: InkWell(
        borderRadius: BorderRadius.circular(8),
        onTap: () => Navigator.push(context,
            MaterialPageRoute(builder: (_) => MatchPage(match))),
        child: Container(
          width: compact ? 196 : null,
          padding: EdgeInsets.fromLTRB(12, compact ? 9 : 12, 12, compact ? 7 : 10),
          child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Row(children: [
                  if (match.live) ...[
                    Container(
                        width: 6,
                        height: 6,
                        decoration: const BoxDecoration(
                            color: Color(kRed), shape: BoxShape.circle)),
                    const SizedBox(width: 5),
                  ],
                  Expanded(
                    child: Text(
                        '${match.competition} · ${match.statusDesc}${match.date.isNotEmpty ? ' · ${match.date}' : ''}',
                        style: TextStyle(
                            fontSize: 11.5,
                            fontWeight:
                                match.live ? FontWeight.w700 : FontWeight.w400,
                            color: match.live
                                ? const Color(kRed)
                                : const Color(0xFF757B85)),
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis),
                  ),
                  if (!compact)
                    const Icon(Icons.chevron_right,
                        size: 16, color: Color(0xFFC3C7CE)),
                ]),
                const SizedBox(height: 5),
                for (var idx = 0; idx < sides.length && idx < 2; idx++)
                  sideRow(idx),
                if (match.scoreCountText.isNotEmpty && !compact)
                  Padding(
                    padding: const EdgeInsets.only(top: 5),
                    child: Text(match.scoreCountText,
                        style: const TextStyle(
                            fontSize: 12, color: Color(0xFF757B85))),
                  ),
                if (match.topName.isNotEmpty && !compact)
                  Padding(
                    padding: const EdgeInsets.only(top: 5),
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
      appBar: topBar(context, '发现', actions: [
        IconButton(
            icon: const Icon(Icons.search),
            onPressed: () => Navigator.push(context,
                MaterialPageRoute(builder: (_) => const SearchPage()))),
      ]),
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
                    padding: const EdgeInsets.only(bottom: 96),
                    children: [
                      if (followed.isNotEmpty) ...[
                        sectionTitle('我的关注'),
                        _zoneGrid(followed
                            .map((z) => Zone(i(z['id']), s(z['name']),
                                s(z['logo']), s(z['count'])))
                            .toList()),
                      ],
                      for (final (name, zones) in _cats) ...[
                        sectionTitle(name),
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
            maxCrossAxisExtent: 240,
            mainAxisExtent: 72,
            crossAxisSpacing: 8,
            mainAxisSpacing: 8),
        itemCount: zones.length,
        itemBuilder: (_, n) {
          final z = zones[n];
          return Card(
            margin: EdgeInsets.zero,
            child: InkWell(
              borderRadius: BorderRadius.circular(8),
              onTap: () => Navigator.push(context,
                  MaterialPageRoute(builder: (_) => ZonePage(z))),
              child: Padding(
                padding: const EdgeInsets.all(12),
                child: Row(children: [
                  ClipRRect(
                      borderRadius: BorderRadius.circular(10),
                      child: netImg(z.logo, w: 44, h: 44)),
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
                                const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
                        if (z.count.isNotEmpty)
                          Text(z.count,
                              style: const TextStyle(
                                  fontSize: 11, color: Color(0xFF757B85))),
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
  bool _loadingMore = false;
  String _cursor = '';
  Object? _error;
  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _loadMore() async {
    if (_loading || _loadingMore || _cursor.isEmpty) return;
    setState(() => _loadingMore = true);
    try {
      final (_, posts, cursor) =
          await HupuApi.zonePosts(widget.zone.topicId, cursor: _cursor);
      if (!mounted) return;
      final seen = _posts.map((e) => e.tid).toSet();
      setState(() {
        _posts = [..._posts, ...posts.where((e) => seen.add(e.tid))];
        _cursor = cursor;
        _loadingMore = false;
      });
    } catch (_) {
      if (mounted) setState(() => _loadingMore = false);
    }
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    try {
      final (info, posts, cursor) =
          await HupuApi.zonePosts(widget.zone.topicId);
      if (mounted) {
        setState(() {
          _info = info;
          _posts = posts;
          _cursor = cursor;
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
                    child: NotificationListener<ScrollNotification>(
                      onNotification: (n) {
                        if (n.metrics.pixels >
                            n.metrics.maxScrollExtent - 600) {
                          _loadMore();
                        }
                        return false;
                      },
                      child: ListView(
                      physics: const AlwaysScrollableScrollPhysics(
                          parent: BouncingScrollPhysics()),
                      padding: const EdgeInsets.only(bottom: 96),
                      children: [
                        // 专区官方头部
                        Card(
                          child: Padding(
                            padding: const EdgeInsets.all(16),
                            child: Row(children: [
                              ClipRRect(
                                  borderRadius: BorderRadius.circular(14),
                                  child: netImg(
                                      _info['logo'] ?? widget.zone.logo,
                                      w: 60,
                                      h: 60)),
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
                                              color: Color(0xFF757B85))),
                                    Text(
                                        '关注 ${_info['followed'] ?? ''} · 帖子 ${_info['threads'] ?? ''}',
                                        style: const TextStyle(fontSize: 12)),
                                  ])),
                              FilledButton(
                                style: FilledButton.styleFrom(
                                    elevation: 0,
                                    padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 8),
                                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(18)),
                                    backgroundColor: _followed
                                        ? const Color(0xFFB8BCC4)
                                        : const Color(kRed)),
                                onPressed: _toggleFollow,
                                child: Text(_followed ? '已关注' : '关注'),
                              ),
                            ]),
                          ),
                        ),
                        ..._posts.map((p) => PostCard(p)),
                        Padding(
                          padding: const EdgeInsets.all(20),
                          child: Center(
                              child: _loadingMore
                                  ? const CircularProgressIndicator()
                                  : Text(_cursor.isEmpty
                                      ? '没有更多了'
                                      : '上滑加载更多')),
                        ),
                      ],
                      ),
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
      appBar: topBar(context, '评分', actions: [
        IconButton(icon: const Icon(Icons.refresh), onPressed: _load),
      ]),
      body: Column(children: [
        officialTabs(
          labels: _tags.map((t) => t.$2).toList(),
          selected: _tag,
          onDoubleTapSelected: _load,
          onTap: (n) {
            if (n != _tag) {
              setState(() => _tag = n);
              _load();
            }
          },
        ),
        Expanded(
          child: _loading
              ? skeletonList()
              : _error != null
                  ? errorRetry(_error!, _load)
                  : RefreshIndicator(
                      onRefresh: _load,
                      color: const Color(kRed),
                      child: Builder(builder: (_) {
                        final rows = <Widget>[];
                        for (final (label, matches) in _days) {
                          rows.add(sectionTitle(label));
                          rows.addAll(matches.map((m) => MatchCard(m)));
                        }
                        if (rows.isEmpty) {
                          rows.add(const Padding(
                              padding: EdgeInsets.all(32),
                              child: Center(child: Text('暂无赛程'))));
                        }
                        return ListView.builder(
                          cacheExtent: 800,
                          physics: const AlwaysScrollableScrollPhysics(
                              parent: BouncingScrollPhysics()),
                          padding: const EdgeInsets.only(bottom: 96),
                          itemCount: rows.length,
                          itemBuilder: (_, n) => rows[n],
                        );
                      }),
                    ),
        ),
      ]),
    );
  }
}

// ---------- 比赛详情 / 评分条目 / 球员 ----------
Widget sectionTitle(String title) => Padding(
      padding: const EdgeInsets.fromLTRB(16, 18, 16, 8),
      child: Row(children: [
        Container(
            width: 3.5,
            height: 16,
            decoration: BoxDecoration(
                color: const Color(kRed),
                borderRadius: BorderRadius.circular(2))),
        const SizedBox(width: 8),
        Expanded(
          child: Text(title,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style:
                  const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
        ),
      ]),
    );

Widget dataTable(List<String> headers, List<List<String>> rows,
    {void Function(int)? onRowTap, double firstWidth = 92}) {
  if (headers.isEmpty || rows.isEmpty) {
    return const Padding(
        padding: EdgeInsets.all(20), child: Center(child: Text('暂无数据')));
  }
  return Card(
    child: SingleChildScrollView(
      scrollDirection: Axis.horizontal,
      physics: const BouncingScrollPhysics(),
      child: DataTable(
        showCheckboxColumn: false,
        headingRowHeight: 34,
        dataRowMinHeight: 36,
        dataRowMaxHeight: 42,
        columnSpacing: 16,
        horizontalMargin: 14,
        dividerThickness: 0.5,
        headingRowColor: WidgetStateProperty.all(const Color(0xFFF4F5F7)),
        columns: [
          for (final h in headers)
            DataColumn(
                label: Text(h,
                    style: const TextStyle(
                        fontSize: 12, fontWeight: FontWeight.w700)))
        ],
        rows: [
          for (var r = 0; r < rows.length; r++)
            DataRow(
              color: WidgetStateProperty.all(
                  r.isOdd ? const Color(0xFFFAFAFB) : Colors.white),
              onSelectChanged:
                  onRowTap == null ? null : (_) => onRowTap(r),
              cells: [
                for (var c = 0; c < headers.length; c++)
                  DataCell(SizedBox(
                    width: c == 0 ? firstWidth : null,
                    child: Text(c < rows[r].length ? rows[r][c] : '',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                            fontSize: 13,
                            fontWeight: c == 0 || headers[c] == '得分'
                                ? FontWeight.w700
                                : FontWeight.normal,
                            color: headers[c] == '得分'
                                ? const Color(kRed)
                                : null)),
                  ))
              ],
            )
        ],
      ),
    ),
  );
}

class MatchPage extends StatefulWidget {
  final MatchItem match;
  const MatchPage(this.match, {super.key});
  @override
  State<MatchPage> createState() => _MatchPageState();
}

class _MatchPageState extends State<MatchPage> {
  Map<String, dynamic> _d = {};
  List<Post> _discuss = [];
  bool _loading = true;
  Object? _error;
  int _tab = 0;
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _load();
    if (widget.match.live) {
      _timer =
          Timer.periodic(const Duration(seconds: 30), (_) => _load(silent: true));
    }
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load({bool silent = false}) async {
    if (!silent) {
      setState(() {
        _loading = true;
        _error = null;
      });
    }
    try {
      final d = await HupuApi.matchDetail(widget.match);
      if (!mounted) return;
      setState(() {
        _d = d;
        _loading = false;
      });
      if (_discuss.isEmpty) {
        try {
          final q = '${s(d['awayName'])} ${s(d['homeName'])}';
          final posts = await HupuApi.search(q);
          if (mounted) setState(() => _discuss = posts);
        } catch (_) {}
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

  List<Map<String, String>> _maps(dynamic v) => l(v)
      .map((e) => m(e).map((k, val) => MapEntry(k, s(val))))
      .toList();

  void _openScoreItem(Map<String, String> item) {
    Navigator.push(
        context,
        MaterialPageRoute(
            builder: (_) => ScoreItemPage(item,
                league: widget.match.league,
                isBasketball: widget.match.isBasketball)));
  }

  Widget _scoreList() {
    final board = m(_d['board']);
    final items = _maps(board['items']);
    final groups = _maps(board['groups']);
    if (items.isEmpty) {
      return const Padding(
          padding: EdgeInsets.all(24),
          child: Center(child: Text('暂无评分数据')));
    }
    Widget tile(Map<String, String> it) {
      final avg = double.tryParse(it['score'] ?? '') ?? 0;
      return Card(
        child: InkWell(
          borderRadius: BorderRadius.circular(8),
          onTap: () => _openScoreItem(it),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(14, 11, 14, 11),
            child: Row(children: [
              ClipRRect(
                  borderRadius: BorderRadius.circular(24),
                  child: netImg(it['logo'] ?? '', w: 48, h: 48)),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(children: [
                        Flexible(
                            child: Text(it['name'] ?? '',
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                    fontSize: 15.5,
                                    fontWeight: FontWeight.w700))),
                        if ((it['label'] ?? '').isNotEmpty) ...[
                          const SizedBox(width: 6),
                          officialBadge(it['label']!),
                        ],
                      ]),
                      if ((it['stats'] ?? '').isNotEmpty) ...[
                        const SizedBox(height: 3),
                        Text(it['stats']!,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                                fontSize: 12.5, color: Color(0xFF6B7078))),
                      ],
                      const SizedBox(height: 3),
                      Text(
                          [
                            if ((it['scoreCount'] ?? '').isNotEmpty)
                              '${it['scoreCount']}人评分',
                            if ((it['commentCount'] ?? '').isNotEmpty)
                              '${it['commentCount']}评论',
                          ].join(' · '),
                          style: const TextStyle(
                              fontSize: 11.5, color: Color(0xFF757B85))),
                    ]),
              ),
              const SizedBox(width: 10),
              Column(crossAxisAlignment: CrossAxisAlignment.end, children: [
                Text(it['score'] ?? '',
                    style: const TextStyle(
                        fontSize: 22,
                        height: 1.1,
                        fontWeight: FontWeight.w800,
                        color: Color(kRed))),
                Row(mainAxisSize: MainAxisSize.min, children: [
                  for (var star = 1; star <= 5; star++)
                    Icon(
                        avg >= star * 2 - 1
                            ? Icons.star
                            : Icons.star_border,
                        size: 11,
                        color: const Color(kRed)),
                ]),
              ]),
            ]),
          ),
        ),
      );
    }

    final grouped = groups
        .where((g) => items.any((it) => it['teamId'] == g['teamId']))
        .toList();
    if (grouped.length < 2) {
      return Column(children: items.map(tile).toList());
    }
    final used = <String>{};
    return Column(children: [
      for (final g in grouped) ...[
        sectionTitle(g['name'] ?? ''),
        ...items.where((it) => it['teamId'] == g['teamId']).map((it) {
          used.add(it['bizNo'] ?? '');
          return tile(it);
        }),
      ],
      if (items.any((it) => !used.contains(it['bizNo']))) ...[
        sectionTitle('其他'),
        ...items.where((it) => !used.contains(it['bizNo'])).map(tile),
      ],
    ]);
  }

  Widget _boxTable(String title, List<Map<String, String>> box) {
    if (box.isEmpty) return const SizedBox.shrink();
    final boardItems = _maps(m(_d['board'])['items']);
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      sectionTitle(title),
      dataTable(
        const ['球员', '时间', '得分', '篮板', '助攻', '抢断', '盖帽', '投篮', '命中率', '三分', '三分率', '罚球', '罚球率', '失误', '犯规', '正负', '评分'],
        box
            .map((x) => [
                  '${x['starter'] == '首发' ? '首发 ' : ''}${x['name'] ?? ''}${x['dnp'] == '1' ? '（未出场）' : ''}',
                  x['mins'] ?? '',
                  x['pts'] ?? '',
                  x['reb'] ?? '',
                  x['ast'] ?? '',
                  x['stl'] ?? '',
                  x['blk'] ?? '',
                  x['fg'] ?? '',
                  x['fgp'] ?? '',
                  x['tp'] ?? '',
                  x['tpp'] ?? '',
                  x['ft'] ?? '',
                  x['ftp'] ?? '',
                  x['to'] ?? '',
                  x['pf'] ?? '',
                  x['pm'] ?? '',
                  x['score'] ?? '',
                ])
            .toList(),
        onRowTap: (r) {
          final x = box[r];
          for (final it in boardItems) {
            if (it['itemId'] == x['playerId'] || it['name'] == x['name']) {
              _openScoreItem(it);
              return;
            }
          }
          if ((x['playerId'] ?? '').isNotEmpty) {
            Navigator.push(
                context,
                MaterialPageRoute(
                    builder: (_) => PlayerPage(x['playerId']!,
                        name: x['name'] ?? '',
                        league: widget.match.league,
                        logo: x['logo'] ?? '')));
          }
        },
      ),
    ]);
  }

  @override
  Widget build(BuildContext context) {
    final match = widget.match;
    final quarter = m(_d['quarter']);
    final tabs = ['战报', '虎扑评分', '统计', '讨论'];
    return SwipeBack(
      child: Scaffold(
        appBar: topBar(context,
            s(_d['competition']).isEmpty ? match.competition : s(_d['competition'])),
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
                      padding: const EdgeInsets.only(bottom: 96),
                      children: [
                        Card(
                          child: Padding(
                            padding: const EdgeInsets.all(20),
                            child: Column(children: [
                              Text(s(_d['statusDesc']),
                                  style: TextStyle(
                                      color: match.live
                                          ? const Color(kRed)
                                          : Colors.grey,
                                      fontWeight: FontWeight.w600)),
                              const SizedBox(height: 12),
                              Row(
                                  mainAxisAlignment:
                                      MainAxisAlignment.spaceEvenly,
                                  children: [
                                    for (final side in [
                                      ('awayName', 'awayLogo', 'awayScore'),
                                      ('homeName', 'homeLogo', 'homeScore'),
                                    ])
                                      GestureDetector(
                                        onTap: () => Navigator.push(
                                            context,
                                            MaterialPageRoute(
                                                builder: (_) => TeamPage(
                                                    s(_d[side.$1]),
                                                    logo: s(_d[side.$2]),
                                                    league: widget.match.league))),
                                        child: Column(children: [
                                        netImg(s(_d[side.$2]),
                                            w: 56, h: 56, fit: BoxFit.contain),
                                        const SizedBox(height: 8),
                                        Text(s(_d[side.$1]),
                                            style: const TextStyle(
                                                fontWeight: FontWeight.w700)),
                                        Text(s(_d[side.$3]),
                                            style: const TextStyle(
                                                fontSize: 34,
                                                height: 1.15,
                                                fontWeight: FontWeight.w800)),
                                        ]),
                                      ),
                                  ]),
                              if (s(_d['meta']).isNotEmpty) ...[
                                const SizedBox(height: 10),
                                Text(s(_d['meta']),
                                    style: const TextStyle(
                                        fontSize: 12, color: Color(0xFF757B85))),
                              ],
                              if (s(_d['raterText']).isNotEmpty)
                                Text(s(_d['raterText']),
                                    style: const TextStyle(
                                        fontSize: 12, color: Color(kRed))),
                            ]),
                          ),
                        ),
                        officialTabs(
                          labels: tabs,
                          selected: _tab,
                          expand: true,
                          onTap: (n) => setState(() => _tab = n),
                        ),
                        if (_tab == 0) ...[
                          if (quarter.isNotEmpty) ...[
                            sectionTitle('单节比分'),
                            dataTable(
                              [
                                '球队',
                                ...l(quarter['labels']).map(s),
                              ],
                              [
                                [
                                  s(_d['awayName']),
                                  ...l(quarter['away']).map(s)
                                ],
                                [
                                  s(_d['homeName']),
                                  ...l(quarter['home']).map(s)
                                ],
                              ],
                              firstWidth: 72,
                            ),
                          ],
                          if (s(_d['report']).isNotEmpty) ...[
                            sectionTitle('战报'),
                            Card(
                              child: Padding(
                                padding: const EdgeInsets.all(16),
                                child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      if (s(_d['reportTitle']).isNotEmpty)
                                        Text(s(_d['reportTitle']),
                                            style: const TextStyle(
                                                fontSize: 16,
                                                fontWeight: FontWeight.w700)),
                                      const SizedBox(height: 8),
                                      Text(s(_d['report']),
                                          style:
                                              const TextStyle(height: 1.6)),
                                    ]),
                              ),
                            ),
                          ],
                          if (_maps(_d['events']).isNotEmpty) ...[
                            sectionTitle('比赛事件'),
                            ..._maps(_d['events']).reversed.take(40).map(
                                (e) => Card(
                                      child: ListTile(
                                        dense: true,
                                        leading: Text(e['quarter'] ?? ''),
                                        title: Text(e['event'] ?? ''),
                                        trailing: Text(e['score'] ?? '',
                                            style: const TextStyle(
                                                fontWeight: FontWeight.w700)),
                                      ),
                                    )),
                          ],
                          if (quarter.isEmpty &&
                              s(_d['report']).isEmpty &&
                              _maps(_d['events']).isEmpty)
                            const Padding(
                                padding: EdgeInsets.all(24),
                                child: Center(child: Text('暂无战报'))),
                        ] else if (_tab == 1) ...[
                          sectionTitle('虎扑评分'),
                          _scoreList(),
                        ] else if (_tab == 2) ...[
                          if (_maps(_d['teamStats']).isNotEmpty) ...[
                            sectionTitle('球队统计'),
                            Card(
                              child: Padding(
                                padding: const EdgeInsets.all(14),
                                child: Column(children: [
                                  Row(children: [
                                    Expanded(
                                        child: Text(s(_d['awayName']),
                                            style: const TextStyle(
                                                fontWeight: FontWeight.w700))),
                                    const SizedBox(width: 90),
                                    Expanded(
                                        child: Text(s(_d['homeName']),
                                            textAlign: TextAlign.end,
                                            style: const TextStyle(
                                                fontWeight: FontWeight.w700))),
                                  ]),
                                  const SizedBox(height: 8),
                                  for (final st in _maps(_d['teamStats']))
                                    Padding(
                                      padding:
                                          const EdgeInsets.symmetric(vertical: 5),
                                      child: Row(children: [
                                        SizedBox(
                                            width: 64,
                                            child: Text(st['away'] ?? '',
                                                style: const TextStyle(
                                                    fontWeight:
                                                        FontWeight.w700))),
                                        Expanded(
                                          child: Column(children: [
                                            Text(st['name'] ?? '',
                                                style: const TextStyle(
                                                    fontSize: 12,
                                                    color: Color(0xFF757B85))),
                                            const SizedBox(height: 3),
                                            Row(children: [
                                              Expanded(
                                                child: LinearProgressIndicator(
                                                  value: () {
                                                    final a = double.tryParse(
                                                            st['awayVal'] ??
                                                                '') ??
                                                        0;
                                                    final h = double.tryParse(
                                                            st['homeVal'] ??
                                                                '') ??
                                                        0;
                                                    final total = a + h;
                                                    return total == 0
                                                        ? 0.5
                                                        : a / total;
                                                  }(),
                                                  color: Color(0xFF757B85),
                                                  backgroundColor:
                                                      const Color(kRed)
                                                          .withValues(alpha: .7),
                                                  minHeight: 5,
                                                ),
                                              ),
                                            ]),
                                          ]),
                                        ),
                                        SizedBox(
                                            width: 64,
                                            child: Text(st['home'] ?? '',
                                                textAlign: TextAlign.end,
                                                style: const TextStyle(
                                                    fontWeight:
                                                        FontWeight.w700))),
                                      ]),
                                    ),
                                ]),
                              ),
                            ),
                          ],
                          _boxTable(
                              '${s(_d['awayName'])} 数据', _maps(_d['awayBox'])),
                          _boxTable(
                              '${s(_d['homeName'])} 数据', _maps(_d['homeBox'])),
                          for (final lu in l(_d['lineups'])) ...[
                            sectionTitle(
                                '${s(m(lu)['team'])} 阵容 ${s(m(lu)['formation'])}'),
                            ..._maps(m(lu)['players']).map((x) => Card(
                                  child: ListTile(
                                    leading: ClipRRect(
                                        borderRadius: BorderRadius.circular(20),
                                        child: netImg(x['logo'] ?? '',
                                            w: 40, h: 40)),
                                    title: Text(
                                        '${x['number'] ?? ''} ${x['name'] ?? ''}'),
                                    subtitle: Text([
                                      x['starter'] ?? '',
                                      x['position'] ?? '',
                                      x['stats'] ?? '',
                                    ].where((e) => e.isNotEmpty).join(' · ')),
                                    trailing: Text(x['score'] ?? '',
                                        style: const TextStyle(
                                            fontWeight: FontWeight.w800,
                                            color: Color(kRed))),
                                  ),
                                )),
                          ],
                          if (_maps(_d['teamStats']).isEmpty &&
                              _maps(_d['homeBox']).isEmpty &&
                              l(_d['lineups']).isEmpty)
                            const Padding(
                                padding: EdgeInsets.all(24),
                                child: Center(child: Text('暂无统计数据'))),
                        ] else ...[
                          sectionTitle('相关讨论'),
                          if (_discuss.isEmpty)
                            const Padding(
                                padding: EdgeInsets.all(24),
                                child: Center(child: Text('暂无讨论')))
                          else
                            ..._discuss.map((post) => PostCard(post)),
                        ],
                      ],
                    ),
                  ),
      ),
    );
  }
}

/// 评分条目：五星打分 + 评论 + 点亮
class ScoreItemPage extends StatefulWidget {
  final Map<String, String> item;
  final String league;
  final bool isBasketball;
  const ScoreItemPage(this.item,
      {super.key, this.league = 'NBA', this.isBasketball = false});
  @override
  State<ScoreItemPage> createState() => _ScoreItemPageState();
}

class _ScoreItemPageState extends State<ScoreItemPage> {
  Map<String, String> _detail = {};
  List<Map<String, String>> _comments = [];
  bool _loading = true;
  bool _busy = false;
  int _myScore = 0;
  final _ctrl = TextEditingController();

  @override
  void initState() {
    super.initState();
    _detail = widget.item;
    _load();
  }

  @override
  void dispose() {
    _ctrl.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    try {
      final results = await Future.wait([
        HupuApi.scoreItemDetail(
            widget.item['bizType'] ?? '', widget.item['bizNo'] ?? ''),
        HupuApi.scoreComments(
            widget.item['bizType'] ?? '', widget.item['bizNo'] ?? ''),
      ]);
      if (!mounted) return;
      setState(() {
        _detail = {...widget.item, ...(results[0] as Map<String, String>)};
        _comments = results[1] as List<Map<String, String>>;
        _myScore = i(_detail['myScore']);
        _loading = false;
      });
    } catch (_) {
      if (mounted) setState(() => _loading = false);
    }
  }

  void _toast(String msg) {
    if (mounted) {
      ScaffoldMessenger.of(context)
          .showSnackBar(SnackBar(content: Text(msg)));
    }
  }

  Future<void> _rate(int star) async {
    if (_busy) return;
    setState(() => _busy = true);
    final score = star * 2;
    final err = _myScore == score
        ? await HupuApi.deleteScore(
            widget.item['bizType'] ?? '', widget.item['bizNo'] ?? '')
        : await HupuApi.saveScore(
            widget.item['bizType'] ?? '', widget.item['bizNo'] ?? '', score);
    if (!mounted) return;
    setState(() => _busy = false);
    if (err != null) {
      _toast(err);
    } else {
      setState(() => _myScore = _myScore == score ? 0 : score);
      _toast(_myScore == 0 ? '已取消评分' : '评分成功');
      _load();
    }
  }

  Future<void> _publish() async {
    final text = _ctrl.text.trim();
    if (text.isEmpty || _busy) return;
    setState(() => _busy = true);
    final err = await HupuApi.publishScoreComment(
        widget.item['bizType'] ?? '', widget.item['bizNo'] ?? '', text);
    if (!mounted) return;
    setState(() => _busy = false);
    if (err != null) {
      _toast(err);
    } else {
      _ctrl.clear();
      _toast('评论成功');
      _load();
    }
  }

  @override
  Widget build(BuildContext context) {
    final d = _detail;
    return SwipeBack(
      child: Scaffold(
        appBar: topBar(context, d['name'] ?? '评分'),
        body: Column(children: [
          Expanded(
            child: RefreshIndicator(
              onRefresh: _load,
              color: const Color(kRed),
              child: ListView(
                physics: const AlwaysScrollableScrollPhysics(
                    parent: BouncingScrollPhysics()),
                padding: const EdgeInsets.only(bottom: 24),
                children: [
                  Card(
                    child: Padding(
                      padding: const EdgeInsets.all(18),
                      child: Column(children: [
                        ClipRRect(
                            borderRadius: BorderRadius.circular(36),
                            child: netImg(d['logo'] ?? '', w: 72, h: 72)),
                        const SizedBox(height: 10),
                        Text(d['name'] ?? '',
                            style: const TextStyle(
                                fontSize: 20, fontWeight: FontWeight.w800)),
                        if ((d['label'] ?? '').isNotEmpty)
                          Text(d['label']!,
                              style: const TextStyle(color: Color(kRed))),
                        if ((d['stats'] ?? '').isNotEmpty)
                          Padding(
                            padding: const EdgeInsets.only(top: 6),
                            child: Text(d['stats']!),
                          ),
                        const SizedBox(height: 10),
                        Text(d['score'] ?? '',
                            style: const TextStyle(
                                fontSize: 36,
                                fontWeight: FontWeight.w800,
                                color: Color(kRed))),
                        Text(
                            '${d['scoreCount'] ?? ''}人评分 · ${d['commentCount'] ?? ''}评论',
                            style: const TextStyle(color: Color(0xFF757B85))),
                        const SizedBox(height: 12),
                        Row(
                          mainAxisAlignment: MainAxisAlignment.center,
                          children: [
                            for (var star = 1; star <= 5; star++)
                              IconButton(
                                iconSize: 34,
                                icon: Icon(
                                  _myScore >= star * 2
                                      ? Icons.star
                                      : Icons.star_border,
                                  color: const Color(kRed),
                                ),
                                onPressed: _busy ? null : () => _rate(star),
                              ),
                          ],
                        ),
                        Text(_myScore > 0 ? '我的评分 $_myScore 分（再点取消）' : '点星打分',
                            style: const TextStyle(color: Color(0xFF757B85))),
                        if (widget.isBasketball &&
                            (d['itemId'] ?? '').isNotEmpty)
                          Padding(
                            padding: const EdgeInsets.only(top: 10),
                            child: FilledButton(
                              style: FilledButton.styleFrom(
                                  backgroundColor: const Color(kRed)),
                              onPressed: () => Navigator.push(
                                  context,
                                  MaterialPageRoute(
                                      builder: (_) => PlayerPage(d['itemId']!,
                                          name: d['name'] ?? '',
                                          league: widget.league,
                                          logo: d['logo'] ?? ''))),
                              child: const Text('球员详情'),
                            ),
                          ),
                      ]),
                    ),
                  ),
                  sectionTitle('评论'),
                  if (_loading)
                    const Padding(
                        padding: EdgeInsets.all(24),
                        child: Center(child: CircularProgressIndicator()))
                  else if (_comments.isEmpty)
                    const Padding(
                        padding: EdgeInsets.all(24),
                        child: Center(child: Text('暂无评论')))
                  else
                    ..._comments.map((c) => Card(
                          child: ListTile(
                            leading: GestureDetector(
                              onTap: (c['uid'] ?? '').isEmpty
                                  ? null
                                  : () => Navigator.push(
                                      context,
                                      MaterialPageRoute(
                                          builder: (_) => UserPage(c['uid']!,
                                              name: c['user'] ?? '',
                                              avatar: c['avatar'] ?? ''))),
                              child: ClipRRect(
                                  borderRadius: BorderRadius.circular(18),
                                  child:
                                      netImg(c['avatar'] ?? '', w: 36, h: 36)),
                            ),
                            title: Row(children: [
                              Flexible(
                                  child: Text(c['user'] ?? '',
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis)),
                              if (i(c['score']) > 0) ...[
                                const SizedBox(width: 6),
                                Text('${c['score']}分',
                                    style: const TextStyle(
                                        color: Color(kRed),
                                        fontWeight: FontWeight.w700)),
                              ],
                            ]),
                            subtitle: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(c['content'] ?? ''),
                                  if ((c['images'] ?? '').isNotEmpty)
                                    Padding(
                                      padding: const EdgeInsets.only(top: 6),
                                      child: Wrap(spacing: 6, children: [
                                        for (final u
                                            in (c['images'] ?? '').split(','))
                                          ClipRRect(
                                              borderRadius:
                                                  BorderRadius.circular(8),
                                              child: netImg(u, w: 90, h: 90)),
                                      ]),
                                    ),
                                  Text(c['date'] ?? '',
                                      style: const TextStyle(
                                          fontSize: 11, color: Color(0xFF757B85))),
                                ]),
                            trailing: TextButton.icon(
                              icon: Icon(
                                  c['hasLight'] == '1'
                                      ? Icons.thumb_up
                                      : Icons.thumb_up_outlined,
                                  size: 16,
                                  color: const Color(kRed)),
                              label: Text(c['lights'] ?? '0'),
                              onPressed: () async {
                                final on = c['hasLight'] != '1';
                                final err = await HupuApi.lightScoreComment(
                                    c['subjectId'] ?? '',
                                    c['commentId'] ?? '',
                                    on);
                                if (err != null) {
                                  _toast(err);
                                } else if (mounted) {
                                  setState(() {
                                    c['hasLight'] = on ? '1' : '';
                                    c['lights'] =
                                        '${i(c['lights']) + (on ? 1 : -1)}';
                                  });
                                }
                              },
                            ),
                          ),
                        )),
                ],
              ),
            ),
          ),
          SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(12, 6, 12, 10),
              child: Row(children: [
                Expanded(
                  child: TextField(
                    controller: _ctrl,
                    decoration: InputDecoration(
                      hintText: '写评论',
                      filled: true,
                      border: OutlineInputBorder(
                          borderRadius: BorderRadius.circular(24),
                          borderSide: BorderSide.none),
                    ),
                    onSubmitted: (_) => _publish(),
                  ),
                ),
                const SizedBox(width: 8),
                FilledButton(
                  style: FilledButton.styleFrom(
                      backgroundColor: const Color(kRed)),
                  onPressed: _busy ? null : _publish,
                  child: const Text('发送'),
                ),
              ]),
            ),
          ),
        ]),
      ),
    );
  }
}

/// 球员详情：资料 / 赛季数据 / 逐场 / 生涯 / 投篮热区 / 荣誉
class PlayerPage extends StatefulWidget {
  final String playerId;
  final String name;
  final String league;
  final String logo;
  const PlayerPage(this.playerId,
      {super.key, this.name = '', this.league = 'NBA', this.logo = ''});
  @override
  State<PlayerPage> createState() => _PlayerPageState();
}

class _PlayerPageState extends State<PlayerPage> {
  Map<String, dynamic> _d = {};
  bool _loading = true;
  Object? _error;
  String _season = '';

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final d = await HupuApi.playerDetail(widget.playerId, widget.league,
          season: _season);
      if (!mounted) return;
      setState(() {
        _d = d;
        if (_season.isEmpty) _season = s(d['season']);
        _loading = false;
      });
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
    final seasons = l(_d['seasons']).map(s).toList();
    final metrics = l(_d['metrics'])
        .map((e) => m(e).map((k, v) => MapEntry(k, s(v))))
        .toList();
    final gameLog = m(_d['gameLog']);
    final career = m(_d['career']);
    final zones = l(_d['zones'])
        .map((e) => m(e).map((k, v) => MapEntry(k, s(v))))
        .toList();
    final awards = l(_d['awards'])
        .map((e) => m(e).map((k, v) => MapEntry(k, s(v))))
        .toList();
    Color zoneColor(String hex) {
      final h = hex.replaceAll('#', '');
      final v = int.tryParse(h, radix: 16);
      return v == null ? Colors.orange : Color(0xFF000000 | v);
    }

    return SwipeBack(
      child: Scaffold(
        appBar: topBar(
            context, s(_d['name']).isEmpty ? widget.name : s(_d['name'])),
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
                      padding: const EdgeInsets.only(bottom: 96),
                      children: [
                        Card(
                          child: Padding(
                            padding: const EdgeInsets.all(18),
                            child: Row(children: [
                              ClipRRect(
                                  borderRadius: BorderRadius.circular(40),
                                  child: netImg(
                                      s(_d['photo']).isEmpty
                                          ? widget.logo
                                          : s(_d['photo']),
                                      w: 80,
                                      h: 80)),
                              const SizedBox(width: 16),
                              Expanded(
                                child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      Text(
                                          s(_d['name']).isEmpty
                                              ? widget.name
                                              : s(_d['name']),
                                          style: const TextStyle(
                                              fontSize: 21,
                                              fontWeight: FontWeight.w800)),
                                      if (s(_d['engName']).isNotEmpty)
                                        Text(s(_d['engName']),
                                            style: const TextStyle(
                                                color: Color(0xFF757B85))),
                                      if (s(_d['alias']).isNotEmpty)
                                        Text('别名 ${s(_d['alias'])}',
                                            style: const TextStyle(
                                                color: Color(0xFF757B85))),
                                      Text([
                                        s(_d['team']),
                                        if (s(_d['number']).isNotEmpty)
                                          '#${s(_d['number'])}',
                                        s(_d['position']),
                                      ].where((e) => e.isNotEmpty).join(' · ')),
                                      Text([
                                        if (s(_d['age']).isNotEmpty)
                                          '${s(_d['age'])}岁',
                                        s(_d['height']),
                                        s(_d['weight']),
                                        s(_d['country']),
                                      ].where((e) => e.isNotEmpty).join(' · '),
                                          style: const TextStyle(
                                              color: Color(0xFF757B85))),
                                      if (s(_d['draft']).isNotEmpty)
                                        Text('选秀 ${s(_d['draft'])}',
                                            style: const TextStyle(
                                                color: Color(0xFF757B85))),
                                      if (s(_d['college']).isNotEmpty)
                                        Text(s(_d['college']),
                                            style: const TextStyle(
                                                color: Color(0xFF757B85))),
                                    ]),
                              ),
                              if (s(_d['teamLogo']).isNotEmpty)
                                GestureDetector(
                                  onTap: () => Navigator.push(
                                      context,
                                      MaterialPageRoute(
                                          builder: (_) => TeamPage(
                                              s(_d['team']),
                                              logo: s(_d['teamLogo']),
                                              league: widget.league))),
                                  child: netImg(s(_d['teamLogo']),
                                      w: 44, h: 44, fit: BoxFit.contain),
                                ),
                            ]),
                          ),
                        ),
                        Builder(builder: (_) {
                          final infos = <(String, String)>[
                            ('球队', s(_d['team'])),
                            ('位置', s(_d['position'])),
                            ('号码', s(_d['number'])),
                            ('年龄', s(_d['age'])),
                            ('身高', s(_d['height'])),
                            ('体重', s(_d['weight'])),
                            ('国籍', s(_d['country'])),
                            ('学校', s(_d['college'])),
                            ('选秀', s(_d['draft'])),
                            ('薪资', s(_d['salary'])),
                          ].where((e) => e.$2.isNotEmpty).toList();
                          if (infos.isEmpty) return const SizedBox.shrink();
                          return Column(children: [
                            sectionTitle('球员资料'),
                            Card(
                              child: Padding(
                                padding: const EdgeInsets.all(14),
                                child: Wrap(
                                  spacing: 10,
                                  runSpacing: 12,
                                  children: [
                                    for (final e in infos)
                                      SizedBox(
                                        width: 104,
                                        child: Column(
                                            crossAxisAlignment:
                                                CrossAxisAlignment.start,
                                            children: [
                                              Text(e.$2,
                                                  maxLines: 1,
                                                  overflow:
                                                      TextOverflow.ellipsis,
                                                  style: const TextStyle(
                                                      fontSize: 14.5,
                                                      fontWeight:
                                                          FontWeight.w700)),
                                              const SizedBox(height: 2),
                                              Text(e.$1,
                                                  style: const TextStyle(
                                                      fontSize: 11.5,
                                                      color:
                                                          Color(0xFF757B85))),
                                            ]),
                                      ),
                                  ],
                                ),
                              ),
                            ),
                          ]);
                        }),
                        if (seasons.isNotEmpty)
                          Card(
                            child: Padding(
                              padding:
                                  const EdgeInsets.symmetric(horizontal: 16),
                              child: Row(children: [
                                const Text('赛季',
                                    style:
                                        TextStyle(fontWeight: FontWeight.w700)),
                                const SizedBox(width: 12),
                                DropdownButton<String>(
                                  value: seasons.contains(_season)
                                      ? _season
                                      : seasons.first,
                                  items: seasons
                                      .map((x) => DropdownMenuItem(
                                          value: x, child: Text(x)))
                                      .toList(),
                                  onChanged: (v) {
                                    if (v == null || v == _season) return;
                                    setState(() => _season = v);
                                    _load();
                                  },
                                ),
                                const Spacer(),
                                Text(widget.league,
                                    style: const TextStyle(
                                        color: Color(kRed),
                                        fontWeight: FontWeight.w700)),
                              ]),
                            ),
                          ),
                        if (metrics.isNotEmpty) ...[
                          sectionTitle('赛季数据'),
                          Builder(builder: (_) {
                            final groups = <String, List<Map<String, String>>>{};
                            for (final x in metrics) {
                              groups.putIfAbsent(
                                  (x['group'] ?? '').isEmpty
                                      ? '基础数据'
                                      : x['group']!,
                                  () => []).add(x);
                            }
                            return Column(children: [
                              for (final entry in groups.entries) ...[
                                Padding(
                                  padding:
                                      const EdgeInsets.fromLTRB(16, 10, 16, 4),
                                  child: Align(
                                    alignment: Alignment.centerLeft,
                                    child: Text(entry.key,
                                        style: const TextStyle(
                                            fontSize: 13.5,
                                            fontWeight: FontWeight.w700,
                                            color: Color(kRed))),
                                  ),
                                ),
                                Card(
                                  child: Padding(
                                    padding: const EdgeInsets.all(14),
                                    child: Wrap(
                                      spacing: 10,
                                      runSpacing: 10,
                                      children: [
                                        for (final x in entry.value)
                                          Container(
                                            width: 104,
                                            padding: const EdgeInsets.all(10),
                                            decoration: BoxDecoration(
                                              color: Theme.of(context)
                                                  .colorScheme
                                                  .surfaceContainerHighest
                                                  .withValues(alpha: .5),
                                              borderRadius:
                                                  BorderRadius.circular(8),
                                            ),
                                            child: Column(children: [
                                              Text(x['value'] ?? '',
                                                  style: const TextStyle(
                                                      fontSize: 17,
                                                      fontWeight:
                                                          FontWeight.w800)),
                                              Text(x['name'] ?? '',
                                                  style: const TextStyle(
                                                      fontSize: 12,
                                                      color: Color(0xFF757B85))),
                                              if ((x['rank'] ?? '')
                                                  .isNotEmpty)
                                                Text(x['rank']!,
                                                    style: const TextStyle(
                                                        fontSize: 11,
                                                        color: Color(kRed))),
                                            ]),
                                          ),
                                      ],
                                    ),
                                  ),
                                ),
                              ],
                            ]);
                          }),
                        ],
                        if (zones.isNotEmpty) ...[
                          sectionTitle('投篮热区'),
                          Card(
                            child: Padding(
                              padding: const EdgeInsets.all(14),
                              child: Wrap(spacing: 8, runSpacing: 8, children: [
                                for (final z in zones)
                                  Container(
                                    width: 96,
                                    padding: const EdgeInsets.all(9),
                                    decoration: BoxDecoration(
                                      color: zoneColor(z['color'] ?? '')
                                          .withValues(alpha: .25),
                                      borderRadius: BorderRadius.circular(10),
                                      border: Border.all(
                                          color: zoneColor(z['color'] ?? '')),
                                    ),
                                    child: Column(children: [
                                      Text(z['fgp'] ?? '',
                                          style: const TextStyle(
                                              fontWeight: FontWeight.w800)),
                                      Text('区域${z['area']}',
                                          style: const TextStyle(fontSize: 11)),
                                      Text('${z['fgm']}/${z['fgs']}',
                                          style: const TextStyle(
                                              fontSize: 11,
                                              color: Color(0xFF757B85))),
                                    ]),
                                  ),
                              ]),
                            ),
                          ),
                        ],
                        sectionTitle('逐场比赛'),
                        dataTable(
                          l(gameLog['headers']).map(s).toList(),
                          l(gameLog['rows'])
                              .map((r) => l(r).map(s).toList())
                              .toList(),
                          firstWidth: 82,
                          onRowTap: (r) {
                            final row = l(l(gameLog['rows'])[r]).map(s).toList();
                            final opponent = row.length > 2 ? row[2] : '';
                            if (opponent.isNotEmpty) {
                              Navigator.push(
                                  context,
                                  MaterialPageRoute(
                                      builder: (_) => TeamPage(opponent,
                                          league: widget.league)));
                            }
                          },
                        ),
                        sectionTitle('生涯历年'),
                        dataTable(
                          l(career['headers']).map(s).toList(),
                          l(career['rows'])
                              .map((r) => l(r).map(s).toList())
                              .toList(),
                          firstWidth: 82,
                          onRowTap: (r) {
                            final row = l(l(career['rows'])[r]).map(s).toList();
                            final season = row.isEmpty ? '' : row.first;
                            if (season.contains('-')) {
                              setState(() => _season = season);
                              _load();
                            }
                          },
                        ),
                        if (awards.isNotEmpty) ...[
                          sectionTitle('荣誉'),
                          ...awards.map((a) => Card(
                                child: ListTile(
                                  leading: const Icon(Icons.emoji_events,
                                      color: Color(kRed)),
                                  title: Text(a['name'] ?? ''),
                                  subtitle: Text(a['years'] ?? ''),
                                  trailing: Text('×${a['count'] ?? ''}',
                                      style: const TextStyle(
                                          fontWeight: FontWeight.w800)),
                                ),
                              )),
                        ],
                        if (s(_d['contract']).isNotEmpty) ...[
                          sectionTitle('合同'),
                          Card(
                            child: Padding(
                              padding: const EdgeInsets.all(16),
                              child: Text(s(_d['contract']),
                                  style: const TextStyle(height: 1.6)),
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
      ),
    );
  }
}



// ---------- 用户个人中心 / 球队 / 大图 ----------
class UserPage extends StatefulWidget {
  final String uid;
  final String name;
  final String avatar;
  const UserPage(this.uid, {super.key, this.name = '', this.avatar = ''});
  @override
  State<UserPage> createState() => _UserPageState();
}

class _UserPageState extends State<UserPage> {
  Map<String, String> _profile = {};
  List<Post> _posts = [];
  List<Map<String, String>> _replies = [];
  int _tab = 0;
  bool _loading = true;
  bool _loadingMore = false;
  String _next = '';
  Object? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load({bool more = false}) async {
    if (more) {
      if (_loadingMore || _next.isEmpty) return;
      setState(() => _loadingMore = true);
    } else {
      setState(() {
        _loading = true;
        _error = null;
        _next = '0';
      });
    }
    try {
      final d = await HupuApi.userSpace(widget.uid,
          tab: _tab, maxTime: more ? _next : '0');
      if (!mounted) return;
      setState(() {
        _profile = m(d['profile']).map((k, v) => MapEntry(k, s(v)));
        final posts = (d['posts'] as List).cast<Post>();
        final replies = (d['replies'] as List).cast<Map<String, String>>();
        if (more) {
          final seen = _posts.map((e) => e.tid).toSet();
          _posts = [..._posts, ...posts.where((e) => seen.add(e.tid))];
          _replies = [..._replies, ...replies];
        } else {
          _posts = posts;
          _replies = replies;
        }
        _next = s(d['next']);
        _loading = false;
        _loadingMore = false;
      });
    } catch (e) {
      if (mounted) {
        setState(() {
          _error = more ? null : e;
          _loading = false;
          _loadingMore = false;
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = _profile;
    Widget stat(String label, String value) => Expanded(
          child: Column(children: [
            Text(value.isEmpty ? '0' : value,
                style: const TextStyle(fontWeight: FontWeight.w800)),
            Text(label,
                style: const TextStyle(fontSize: 11, color: Color(0xFF757B85))),
          ]),
        );
    return SwipeBack(
      child: Scaffold(
        appBar: topBar(context, '个人中心'),
        body: _loading
            ? skeletonList()
            : _error != null
                ? errorRetry(_error!, _load)
                : NotificationListener<ScrollNotification>(
                    onNotification: (n) {
                      if (n.metrics.pixels > n.metrics.maxScrollExtent - 600) {
                        _load(more: true);
                      }
                      return false;
                    },
                    child: ListView(
                      physics: const AlwaysScrollableScrollPhysics(
                          parent: BouncingScrollPhysics()),
                      padding: const EdgeInsets.only(bottom: 96),
                      children: [
                        Card(
                          child: Padding(
                            padding: const EdgeInsets.all(18),
                            child: Column(children: [
                              Row(children: [
                                ClipRRect(
                                    borderRadius: BorderRadius.circular(34),
                                    child: netImg(
                                        (p['avatar'] ?? '').isEmpty
                                            ? widget.avatar
                                            : p['avatar']!,
                                        w: 68,
                                        h: 68)),
                                const SizedBox(width: 14),
                                Expanded(
                                  child: Column(
                                      crossAxisAlignment:
                                          CrossAxisAlignment.start,
                                      children: [
                                        Row(children: [
                                          Flexible(
                                            child: Text(
                                                (p['name'] ?? '').isEmpty
                                                    ? widget.name
                                                    : p['name']!,
                                                maxLines: 1,
                                                overflow: TextOverflow.ellipsis,
                                                style: const TextStyle(
                                                    fontSize: 19,
                                                    fontWeight:
                                                        FontWeight.w800)),
                                          ),
                                          if ((p['level'] ?? '').isNotEmpty)
                                            Container(
                                              margin: const EdgeInsets.only(
                                                  left: 8),
                                              padding:
                                                  const EdgeInsets.symmetric(
                                                      horizontal: 6,
                                                      vertical: 1),
                                              decoration: BoxDecoration(
                                                  color: Colors.orange
                                                      .withValues(alpha: .15),
                                                  borderRadius:
                                                      BorderRadius.circular(4)),
                                              child: Text(p['level']!,
                                                  style: const TextStyle(
                                                      fontSize: 11,
                                                      color: Colors.orange)),
                                            ),
                                        ]),
                                        Text('ID ${widget.uid}',
                                            style: const TextStyle(
                                                fontSize: 12,
                                                color: Color(0xFF757B85))),
                                        Text([
                                          p['location'] ?? '',
                                          p['reg'] ?? '',
                                        ].where((e) => e.isNotEmpty).join(' · '),
                                            style: const TextStyle(
                                                fontSize: 12,
                                                color: Color(0xFF757B85))),
                                      ]),
                                ),
                              ]),
                              const SizedBox(height: 16),
                              Row(children: [
                                stat('关注', p['follow'] ?? ''),
                                stat('粉丝', p['fans'] ?? ''),
                                stat('发帖', p['posts'] ?? ''),
                                stat('回帖', p['replies'] ?? ''),
                                stat('被推荐', p['recommend'] ?? ''),
                                stat('被点亮', p['lights'] ?? ''),
                              ]),
                            ]),
                          ),
                        ),
                        Padding(
                          padding: const EdgeInsets.fromLTRB(12, 10, 12, 4),
                          child: SegmentedButton<int>(
                            segments: const [
                              ButtonSegment(value: 0, label: Text('帖子')),
                              ButtonSegment(value: 1, label: Text('回复')),
                            ],
                            selected: {_tab},
                            onSelectionChanged: (v) {
                              setState(() => _tab = v.first);
                              _load();
                            },
                          ),
                        ),
                        if (_tab == 0)
                          ..._posts.map((post) => PostCard(post))
                        else
                          ..._replies.map((r) => Card(
                                child: ListTile(
                                  title: Text(r['content'] ?? '',
                                      maxLines: 3,
                                      overflow: TextOverflow.ellipsis),
                                  subtitle: Text(r['title'] ?? '',
                                      maxLines: 1,
                                      overflow: TextOverflow.ellipsis),
                                  trailing: Text('亮了 ${r['lights'] ?? '0'}',
                                      style: const TextStyle(
                                          color: Color(kRed))),
                                  onTap: (r['tid'] ?? '').isEmpty
                                      ? null
                                      : () => Navigator.push(
                                          context,
                                          MaterialPageRoute(
                                              builder: (_) => PostPage(Post(
                                                  r['tid']!,
                                                  r['title'] ?? '')))),
                                ),
                              )),
                        Padding(
                          padding: const EdgeInsets.all(20),
                          child: Center(
                              child: _loadingMore
                                  ? const CircularProgressIndicator()
                                  : Text(_next.isEmpty ? '没有更多了' : '上滑加载更多')),
                        ),
                      ],
                    ),
                  ),
      ),
    );
  }
}

class TeamPage extends StatefulWidget {
  final String name;
  final String logo;
  final String league;
  const TeamPage(this.name, {super.key, this.logo = '', this.league = 'nba'});
  @override
  State<TeamPage> createState() => _TeamPageState();
}

class _TeamPageState extends State<TeamPage> {
  List<Post> _posts = [];
  List<MatchItem> _matches = [];
  bool _loading = true;
  bool _loadingMore = false;
  bool _hasMore = true;
  int _page = 1;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() => _loading = true);
    try {
      final results = await Future.wait([
        HupuApi.search(widget.name).catchError((_) => <Post>[]),
        HupuApi.schedule(widget.league.toLowerCase())
            .catchError((_) => <(String, List<MatchItem>)>[]),
      ]);
      if (!mounted) return;
      final days = results[1] as List<(String, List<MatchItem>)>;
      setState(() {
        _posts = results[0] as List<Post>;
        _matches = days
            .expand((d) => d.$2)
            .where((match) =>
                match.sides.any((side) => side['name'] == widget.name))
            .toList();
        _page = 1;
        _hasMore = _posts.length >= 6;
        _loading = false;
      });
    } catch (_) {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _loadMore() async {
    if (_loadingMore || !_hasMore) return;
    setState(() => _loadingMore = true);
    try {
      final more = await HupuApi.search(widget.name, page: _page + 1);
      if (!mounted) return;
      final seen = _posts.map((e) => e.tid).toSet();
      setState(() {
        _posts = [..._posts, ...more.where((e) => seen.add(e.tid))];
        _page++;
        _hasMore = more.length >= 6;
        _loadingMore = false;
      });
    } catch (_) {
      if (mounted) setState(() => _loadingMore = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return SwipeBack(
      child: Scaffold(
        appBar: topBar(context, widget.name),
        body: _loading
            ? skeletonList()
            : NotificationListener<ScrollNotification>(
                onNotification: (n) {
                  if (n.metrics.pixels > n.metrics.maxScrollExtent - 600) {
                    _loadMore();
                  }
                  return false;
                },
                child: ListView(
                  physics: const AlwaysScrollableScrollPhysics(
                      parent: BouncingScrollPhysics()),
                  padding: const EdgeInsets.only(bottom: 96),
                  children: [
                    Card(
                      child: Padding(
                        padding: const EdgeInsets.all(18),
                        child: Row(children: [
                          netImg(widget.logo,
                              w: 64, h: 64, fit: BoxFit.contain),
                          const SizedBox(width: 14),
                          Text(widget.name,
                              style: const TextStyle(
                                  fontSize: 21, fontWeight: FontWeight.w800)),
                        ]),
                      ),
                    ),
                    if (_matches.isNotEmpty) ...[
                      sectionTitle('赛程'),
                      ..._matches.take(20).map((match) => MatchCard(match)),
                    ],
                    sectionTitle('球队资讯'),
                    ..._posts.map((post) => PostCard(post)),
                    Padding(
                      padding: const EdgeInsets.all(20),
                      child: Center(
                          child: _loadingMore
                              ? const CircularProgressIndicator()
                              : Text(_hasMore ? '上滑加载更多' : '没有更多了')),
                    ),
                  ],
                ),
              ),
      ),
    );
  }
}

class ImagePage extends StatelessWidget {
  final String url;
  const ImagePage(this.url, {super.key});
  @override
  Widget build(BuildContext context) {
    return SwipeBack(
      child: Scaffold(
        backgroundColor: Colors.black,
        appBar: AppBar(
          backgroundColor: Colors.black,
          foregroundColor: Colors.white,
          title: const Text('图片'),
          actions: [
            IconButton(
              icon: const Icon(Icons.copy),
              onPressed: () async {
                await Clipboard.setData(ClipboardData(text: url));
                if (context.mounted) {
                  ScaffoldMessenger.of(context).showSnackBar(
                      const SnackBar(content: Text('图片链接已复制')));
                }
              },
            ),
          ],
        ),
        body: Center(
          child: InteractiveViewer(
            minScale: 0.5,
            maxScale: 5,
            child: Image.network(url, fit: BoxFit.contain),
          ),
        ),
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
  bool _loadingMore = false;
  bool _hasMore = true;
  int _page = 1;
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
          _page = 1;
          _hasMore = r.length >= 6;
          _loading = false;
        });
      }
    } catch (_) {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _loadMore() async {
    if (_loading || _loadingMore || !_hasMore || _last.isEmpty) return;
    setState(() => _loadingMore = true);
    try {
      final r = await HupuApi.search(_last, page: _page + 1);
      if (!mounted) return;
      final seen = _results.map((e) => e.tid).toSet();
      setState(() {
        _results = [..._results, ...r.where((e) => seen.add(e.tid))];
        _page++;
        _hasMore = r.length >= 6;
        _loadingMore = false;
      });
    } catch (_) {
      if (mounted) setState(() => _loadingMore = false);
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
              hintText: '搜索帖子、专区、球队',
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
                  ? NotificationListener<ScrollNotification>(
                      onNotification: (n) {
                        if (n.metrics.pixels >
                            n.metrics.maxScrollExtent - 600) {
                          _loadMore();
                        }
                        return false;
                      },
                      child: ListView.builder(
                          physics: const BouncingScrollPhysics(),
                          padding: const EdgeInsets.only(bottom: 96),
                          itemCount: _results.length + 1,
                          itemBuilder: (_, n) => n == _results.length
                              ? Padding(
                                  padding: const EdgeInsets.all(20),
                                  child: Center(
                                      child: _loadingMore
                                          ? const CircularProgressIndicator()
                                          : Text(_hasMore
                                              ? '上滑加载更多'
                                              : '没有更多了')))
                              : PostCard(_results[n])),
                    )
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
                      Row(children: [
                        Container(
                            width: 3.5,
                            height: 16,
                            decoration: BoxDecoration(
                                color: const Color(kRed),
                                borderRadius: BorderRadius.circular(2))),
                        const SizedBox(width: 8),
                        const Text('热门搜索',
                            style: TextStyle(
                                fontSize: 16, fontWeight: FontWeight.w700)),
                      ]),
                      const SizedBox(height: 10),
                      Card(
                        margin: EdgeInsets.zero,
                        child: Column(children: [
                          for (var n = 0; n < _hot.length; n++)
                            ListTile(
                              dense: true,
                              leading: SizedBox(
                                width: 22,
                                child: Text('${n + 1}',
                                    textAlign: TextAlign.center,
                                    style: TextStyle(
                                        fontSize: 15,
                                        fontWeight: FontWeight.w800,
                                        color: n < 3
                                            ? const Color(kRed)
                                            : const Color(0xFF8A9099))),
                              ),
                              title: Text(_hot[n],
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis),
                              trailing: const Icon(Icons.chevron_right,
                                  size: 16, color: Color(0xFFC3C7CE)),
                              onTap: () {
                                _ctrl.text = _hot[n];
                                _last = '';
                                _search(_hot[n]);
                              },
                            ),
                        ]),
                      ),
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
                                      fontSize: 20,
                                      height: 1.35,
                                      fontWeight: FontWeight.w800)),
                              const SizedBox(height: 10),
                              Row(children: [
                                GestureDetector(
                                  onTap: s(d['authorUid']).isEmpty
                                      ? null
                                      : () => Navigator.push(
                                          context,
                                          MaterialPageRoute(
                                              builder: (_) => UserPage(
                                                  s(d['authorUid']),
                                                  name: s(d['author']),
                                                  avatar: s(d['avatar'])))),
                                  child: Row(children: [
                                    CircleAvatar(
                                        radius: 16,
                                        backgroundImage: s(d['avatar']).isEmpty
                                            ? null
                                            : NetworkImage(s(d['avatar']))),
                                    const SizedBox(width: 8),
                                    Text(s(d['author']),
                                        style: const TextStyle(
                                            fontWeight: FontWeight.w600)),
                                  ]),
                                ),
                                const SizedBox(width: 8),
                                Text(s(d['time']),
                                    style: const TextStyle(
                                        fontSize: 12, color: Color(0xFF757B85))),
                              ]),
                              const SizedBox(height: 14),
                              SelectableText(s(d['content']),
                                  style: const TextStyle(
                                      fontSize: 16, height: 1.65)),
                              for (final img in (d['images'] as List))
                                Padding(
                                  padding: const EdgeInsets.only(top: 12),
                                  child: GestureDetector(
                                    onTap: () => Navigator.push(
                                        context,
                                        MaterialPageRoute(
                                            builder: (_) =>
                                                ImagePage(img as String))),
                                    child: ClipRRect(
                                        borderRadius: BorderRadius.circular(8),
                                        child: netImg(img as String)),
                                  ),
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
                                      onTap: () async {
                                        await Clipboard.setData(
                                            ClipboardData(text: link));
                                        if (context.mounted) {
                                          ScaffoldMessenger.of(context)
                                              .showSnackBar(const SnackBar(
                                                  content: Text('链接已复制')));
                                        }
                                      },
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
                                    GestureDetector(
                                      onTap: (c['uid'] ?? '').isEmpty
                                          ? null
                                          : () => Navigator.push(
                                              context,
                                              MaterialPageRoute(
                                                  builder: (_) => UserPage(
                                                      c['uid']!,
                                                      name: c['user']!,
                                                      avatar: c['avatar']!))),
                                      child: Row(children: [
                                        CircleAvatar(
                                            radius: 14,
                                            backgroundImage:
                                                c['avatar']!.isEmpty
                                                    ? null
                                                    : NetworkImage(
                                                        c['avatar']!)),
                                        const SizedBox(width: 8),
                                        Text(c['user']!,
                                            style: const TextStyle(
                                                fontWeight: FontWeight.w600)),
                                      ]),
                                    ),
                                    const Spacer(),
                                    Text('亮了 ${c['lights']}',
                                        style: const TextStyle(
                                            fontSize: 12,
                                            color: Color(kRed))),
                                  ]),
                                  const SizedBox(height: 8),
                                  SelectableText(c['content']!,
                                      style: const TextStyle(fontSize: 15, height: 1.55)),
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
              padding: const EdgeInsets.fromLTRB(18, 20, 18, 20),
              child: Row(children: [
                const CircleAvatar(
                    radius: 30,
                    backgroundColor: Color(kRed),
                    child: Icon(Icons.person, color: Colors.white, size: 32)),
                const SizedBox(width: 14),
                Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Text(loggedIn ? '已登录' : '未登录',
                      style: const TextStyle(
                          fontSize: 18, fontWeight: FontWeight.w800)),
                  const Text('HupuHub · 无广告',
                      style: TextStyle(color: Color(0xFF757B85))),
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
              const Spacer(),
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
          _section('底栏样式', [
            ListTile(
              title: const Text('底栏玻璃'),
              subtitle: const Text('磨砂玻璃 / 液态玻璃，本地保存'),
              trailing: SegmentedButton<String>(
                segments: const [
                  ButtonSegment(value: 'frosted', label: Text('磨砂')),
                  ButtonSegment(value: 'liquid', label: Text('液态')),
                ],
                selected: {bottomStyle.value},
                onSelectionChanged: (v) => setState(() {
                  bottomStyle.value = v.first;
                  Store.data['bottomStyle'] = v.first;
                  Store.save();
                }),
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
