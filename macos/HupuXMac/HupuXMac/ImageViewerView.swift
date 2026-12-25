//
//  ImageViewerView.swift
//  HupuXMac
//
//  图片大图查看：帖子正文 / 评论图片点击后在 sheet 中查看，
//  支持双指缩放（MagnifyGesture）、按钮缩放、拖拽平移、
//  保存到本地（NSSavePanel）、复制图片链接、在浏览器打开原图。
//  注：GIF 在 AsyncImage 中只显示静态帧，保存 / 浏览器打开的是原文件。
//

import AppKit
import SwiftUI
import UniformTypeIdentifiers

/// sheet(item:) 用的包装，URL 本身不是 Identifiable。
struct ImageViewerItem: Identifiable {
    let url: URL
    var id: String { url.absoluteString }
}

struct ImageViewerView: View {
    let url: URL

    @Environment(\.dismiss) private var dismiss
    @State private var scale: CGFloat = 1
    @State private var baseScale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var baseOffset: CGSize = .zero
    @State private var saving = false
    @State private var notice: String?

    var body: some View {
        VStack(spacing: 0) {
            toolbar
            Divider()
            imageArea
            if let notice {
                Divider()
                Text(notice)
                    .scaledFont(12)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
            }
        }
        .frame(minWidth: 720, minHeight: 520)
        .systemBackButtonHidden()
    }

    private var toolbar: some View {
        HStack(spacing: 10) {
            Button {
                setScale(scale / 1.25)
            } label: {
                Image(systemName: "minus.magnifyingglass")
            }
            .help("缩小")
            .disabled(scale <= 0.25)

            Text("\(Int(scale * 100))%")
                .scaledFont(12, monospacedDigit: true)
                .frame(width: 52)

            Button {
                setScale(scale * 1.25)
            } label: {
                Image(systemName: "plus.magnifyingglass")
            }
            .help("放大")
            .disabled(scale >= 8)

            Button("适应窗口") { resetZoom() }
                .help("恢复 100% 并居中")

            Spacer()

            Button {
                copyLink()
            } label: {
                Label("复制链接", systemImage: "link")
            }

            Button {
                NSWorkspace.shared.open(url)
            } label: {
                Label("浏览器打开", systemImage: "safari")
            }

            Button {
                Task { await saveImage() }
            } label: {
                Label(saving ? "保存中…" : "保存图片",
                      systemImage: "square.and.arrow.down")
            }
            .disabled(saving)

            Button("关闭") { dismiss() }
                .keyboardShortcut(.cancelAction)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
    }

    private var imageArea: some View {
        GeometryReader { geometry in
            AsyncImage(url: url) { phase in
                switch phase {
                case .success(let image):
                    image
                        .resizable()
                        .scaledToFit()
                        .frame(width: geometry.size.width,
                               height: geometry.size.height)
                        .scaleEffect(scale)
                        .offset(offset)
                        .gesture(magnifyGesture)
                        .gesture(dragGesture)
                        .onTapGesture(count: 2) {
                            if scale > 1 { resetZoom() } else { setScale(2) }
                        }
                case .failure:
                    VStack(spacing: 10) {
                        Image(systemName: "photo.badge.exclamationmark")
                            .scaledFont(26)
                            .foregroundStyle(.secondary)
                        Text("图片加载失败").foregroundStyle(.secondary)
                        Button("在浏览器打开") { NSWorkspace.shared.open(url) }
                    }
                    .frame(width: geometry.size.width,
                           height: geometry.size.height)
                default:
                    ProgressView()
                        .frame(width: geometry.size.width,
                               height: geometry.size.height)
                }
            }
        }
        .background(Color.black.opacity(0.88))
        .clipped()
    }

    private var magnifyGesture: some Gesture {
        MagnifyGesture()
            .onChanged { value in
                scale = clamped(baseScale * value.magnification)
            }
            .onEnded { _ in
                baseScale = scale
                if scale <= 1 { offset = .zero; baseOffset = .zero }
            }
    }

    private var dragGesture: some Gesture {
        DragGesture()
            .onChanged { value in
                guard scale > 1 else { return }
                offset = CGSize(
                    width: baseOffset.width + value.translation.width,
                    height: baseOffset.height + value.translation.height)
            }
            .onEnded { _ in baseOffset = offset }
    }

    private func clamped(_ value: CGFloat) -> CGFloat {
        min(8, max(0.25, value))
    }

    private func setScale(_ value: CGFloat) {
        withAnimation(.easeOut(duration: 0.15)) {
            scale = clamped(value)
            baseScale = scale
            if scale <= 1 { offset = .zero; baseOffset = .zero }
        }
    }

    private func resetZoom() {
        withAnimation(.easeOut(duration: 0.15)) {
            scale = 1
            baseScale = 1
            offset = .zero
            baseOffset = .zero
        }
    }

    private func copyLink() {
        let pasteboard = NSPasteboard.general
        pasteboard.clearContents()
        pasteboard.setString(url.absoluteString, forType: .string)
        notice = "图片链接已复制"
    }

    @MainActor
    private func saveImage() async {
        saving = true
        defer { saving = false }
        do {
            let (data, response) = try await URLSession.shared.data(from: url)
            // 校验状态码：404/防盗链返回的错误页不能当图片存下来
            if let http = response as? HTTPURLResponse,
               !(200..<300).contains(http.statusCode) {
                notice = "保存失败：服务器返回 \(http.statusCode)"
                return
            }
            guard !data.isEmpty else {
                notice = "保存失败：图片数据为空"
                return
            }
            let panel = NSSavePanel()
            panel.title = "保存图片"
            panel.canCreateDirectories = true
            panel.allowedContentTypes = [.image]
            let filename = url.lastPathComponent
            panel.nameFieldStringValue = filename.isEmpty ? "image.jpg" : filename
            guard panel.runModal() == .OK, let destination = panel.url else {
                return
            }
            try data.write(to: destination, options: .atomic)
            notice = "已保存到 \(destination.path)"
        } catch {
            notice = "保存失败：\(error.localizedDescription)"
        }
    }
}
