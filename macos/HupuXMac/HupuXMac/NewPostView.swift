//
//  NewPostView.swift
//  HupuXMac
//
//  发帖：纯文字/图片走 createThread；带视频走 createVideoThread
//  （上传视频 → 取封面 → 算 key），与 iOS 版同一流程，
//  文件选择换成 macOS 的 fileImporter。
//

import Shared
import SwiftUI
import UniformTypeIdentifiers

struct NewPostView: View {
    let topicId: Int32
    let zoneName: String
    var onPosted: (() -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var content = ""
    @State private var imageUrls: [String] = []
    @State private var uploadingImages = false
    @State private var showImageImporter = false

    @State private var videoUrl: String?
    @State private var coverUrl: String?
    @State private var objectKey: String?
    @State private var uploadingVideo = false
    @State private var videoProgress: Double = 0
    @State private var showVideoImporter = false
    @State private var creationType = "REPRINT"   // REPRINT=转载, ORIGINAL=原创

    @State private var posting = false
    @State private var errorText: String?

    private var hasVideo: Bool { videoUrl != nil }
    private var isBusy: Bool { posting || uploadingVideo || uploadingImages }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("发帖到「\(zoneName)」").scaledFont(13, weight: .semibold)
                Spacer()
                Button("取消") { dismiss() }.disabled(isBusy)
                Button(posting ? "发布中…" : "发布") {
                    Task { await post() }
                }
                .buttonStyle(.borderedProminent)
                .keyboardShortcut(.defaultAction)
                .disabled(isBusy
                          || title.trimmingCharacters(
                              in: .whitespacesAndNewlines).isEmpty)
            }
            .padding(14)
            Divider()

            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    TextField("标题", text: $title)
                        .textFieldStyle(.roundedBorder)
                        .scaledFont(15, weight: .semibold)

                    TextEditor(text: $content)
                        .scaledFont(13)
                        .frame(minHeight: 180)
                        .overlay(RoundedRectangle(cornerRadius: 6)
                            .stroke(Color.secondary.opacity(0.3)))
                        .overlay(alignment: .topLeading) {
                            if content.isEmpty {
                                Text("正文…")
                                    .foregroundStyle(.secondary)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 8)
                                    .allowsHitTesting(false)
                            }
                        }

                    if !hasVideo {
                        imageSection
                    }
                    if imageUrls.isEmpty {
                        videoSection
                    }

                    if let errorText {
                        Text(errorText)
                            .scaledFont(12)
                            .foregroundStyle(Color.red)
                    }
                }
                .padding(16)
            }
        }
        .frame(width: 640, height: 560)
        // 上传/发布中禁止滑动/点击外部误关丢草稿
        .interactiveDismissDisabled(isBusy)
        .fileImporter(isPresented: $showImageImporter,
                      allowedContentTypes: [.image],
                      allowsMultipleSelection: true) { result in
            if case .success(let urls) = result {
                Task { await uploadImages(urls) }
            }
        }
        .fileImporter(isPresented: $showVideoImporter,
                      allowedContentTypes: [.movie],
                      allowsMultipleSelection: false) { result in
            if case .success(let urls) = result, let url = urls.first {
                Task { await uploadVideo(url) }
            }
        }
    }

    private var imageSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Button {
                    showImageImporter = true
                } label: {
                    Label(uploadingImages ? "图片上传中…" : "添加图片",
                          systemImage: "photo")
                }
                .disabled(uploadingImages)
                if uploadingImages { ProgressView().controlSize(.small) }
            }
            if !imageUrls.isEmpty {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 110), spacing: 10)],
                          alignment: .leading, spacing: 10) {
                    ForEach(Array(imageUrls.enumerated()), id: \.offset) { index, url in
                        ZStack(alignment: .topTrailing) {
                            AsyncImage(url: URL(string: url)) { phase in
                                if let image = phase.image {
                                    image.resizable().scaledToFill()
                                } else {
                                    Color.secondary.opacity(0.12)
                                }
                            }
                            .frame(width: 110, height: 82)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            Button {
                                // 按值删首个匹配，避免列表变化后 index 越界/误删
                                if let target = imageUrls.firstIndex(of: url) {
                                    imageUrls.remove(at: target)
                                }
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(.white, .black.opacity(0.5))
                            }
                            .buttonStyle(.plain)
                            .padding(4)
                        }
                    }
                }
            }
        }
    }

    private var videoSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let coverUrl {
                HStack(spacing: 12) {
                    ZStack {
                        AsyncImage(url: URL(string: coverUrl)) { phase in
                            if let image = phase.image {
                                image.resizable().scaledToFill()
                            } else {
                                Color.secondary.opacity(0.12)
                            }
                        }
                        .frame(width: 120, height: 76)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        Image(systemName: "play.circle.fill")
                            .scaledFont(22)
                            .foregroundStyle(.white.opacity(0.9))
                    }
                    Text("已添加视频").foregroundStyle(.secondary)
                    Spacer()
                    Button {
                        videoUrl = nil
                        self.coverUrl = nil
                        objectKey = nil
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                    }
                    .buttonStyle(.plain)
                }
                Picker("", selection: $creationType) {
                    Text("转载").tag("REPRINT")
                    Text("原创").tag("ORIGINAL")
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .frame(width: 200)
            } else {
                HStack {
                    Button {
                        showVideoImporter = true
                    } label: {
                        Label(uploadingVideo
                              ? "视频上传中 \(Int(videoProgress * 100))%"
                              : "添加视频",
                              systemImage: "video")
                    }
                    .disabled(uploadingVideo)
                    if uploadingVideo {
                        ProgressView(value: videoProgress)
                            .frame(width: 120)
                    }
                }
            }
        }
    }

    private func uploadImages(_ urls: [URL]) async {
        guard !uploadingImages, !posting else { return }
        uploadingImages = true
        errorText = nil
        defer { uploadingImages = false }
        for url in urls {
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            do {
                let data = try Data(contentsOf: url)
                let uploaded = try await HupuUploader().uploadImage(data)
                imageUrls.append(uploaded)
            } catch {
                errorText = "图片上传失败：\(error.localizedDescription)"
            }
        }
    }

    private func uploadVideo(_ url: URL) async {
        guard !uploadingVideo, !posting else { return }
        uploadingVideo = true
        videoProgress = 0
        errorText = nil
        defer { uploadingVideo = false }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        do {
            let uploaded = try await HupuUploader().uploadVideo(fileURL: url) {
                uploadedBytes, total in
                let progress = total > 0
                    ? Double(uploadedBytes) / Double(total) : 0
                Task { @MainActor in videoProgress = progress }
            }
            coverUrl = try await Deps.shared.desktopScraper
                .getVideoCover(videoUrl: uploaded.videoUrl)
            videoUrl = uploaded.videoUrl
            objectKey = uploaded.objectKey
        } catch {
            errorText = "视频上传失败：\(error.localizedDescription)"
        }
    }

    private func post() async {
        guard !isBusy else { return }
        posting = true
        errorText = nil
        defer { posting = false }
        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let desc = content.trimmingCharacters(in: .whitespacesAndNewlines)
        do {
            if let videoUrl, let coverUrl, let objectKey {
                let millis = String(Int64(Date().timeIntervalSince1970 * 1000))
                let key = Data((objectKey + millis).utf8).base64EncodedString()
                _ = try await Deps.shared.desktopScraper.createVideoThread(
                    topicId: topicId, title: trimmedTitle, desc: desc,
                    videoUrl: videoUrl, coverUrl: coverUrl,
                    videoInfoKey: key, creationType: creationType, containsAi: 0)
            } else {
                let imageHtml = imageUrls
                    .map { "<img src=\"\($0)\" />" }.joined()
                _ = try await Deps.shared.desktopScraper.createThread(
                    topicId: topicId, title: trimmedTitle,
                    content: desc + imageHtml)
            }
            onPosted?()
            dismiss()
        } catch {
            errorText = error.localizedDescription
        }
    }
}
