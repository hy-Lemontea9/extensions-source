class PrivateMangaLibrary extends ComicSource {
  name = "私人漫画库";
  key = "private_manga_library_bh3";
  version = "1.1.5";
  minAppVersion = "1.16.0";
  url = "";

  _cacheComics = null;
  _cacheTime = 0;
  _cacheTTL = 30 * 1000;

  settings = {
    server_url: {
      title: "手机 A 服务器地址",
      type: "input",
      default: "http://127.0.0.1:8000",
    },
  };

  get baseUrl() {
    let raw = this.loadSetting("server_url");
    let url = typeof raw === "string" && raw.trim() ? raw.trim() : "http://127.0.0.1:8000";
    if (!/^https?:\/\//i.test(url)) {
      url = "http://" + url;
    }
    return url.replace(/\/+$/, "");
  }

  fixUrl(rawUrl) {
    if (!rawUrl || rawUrl === "null") return "";
    let clean = String(rawUrl)
      .trim()
      .replace(/%3F/gi, "?")
      .replace(/%3D/gi, "=")
      .replace(/%26/gi, "&");
    if (/^https?:\/\//i.test(clean)) return clean;
    return `${this.baseUrl}${clean.startsWith("/") ? clean : "/" + clean}`;
  }

  async fetchAllComics(forceRefresh = false) {
    let now = Date.now();
    if (!forceRefresh && this._cacheComics && now - this._cacheTime < this._cacheTTL) {
      return this._cacheComics;
    }

    let res = await Network.get(`${this.baseUrl}/manga`);
    if (res.status !== 200) {
      throw `请求失败: HTTP ${res.status}`;
    }

    let array = JSON.parse(res.body);
    let comics = (Array.isArray(array) ? array : []).map((obj) => {
      let sourceName = obj && obj.source ? String(obj.source).trim() : "未分类";
      let coverUrl = this.fixUrl(obj ? obj.cover : "");
      return new Comic({
        id: String((obj && obj.id) ?? ""),
        title: String((obj && obj.title) ?? "未命名"),
        subTitle: sourceName,
        cover: coverUrl || `${this.baseUrl}/favicon.ico`,
        tags: [sourceName],
        description: "",
      });
    });

    this._cacheComics = comics;
    this._cacheTime = now;
    return comics;
  }

  explore = [
    {
      title: "私人书库",
      type: "singlePageWithMultiPart",
      load: async () => {
        let comics = await this.fetchAllComics(true);
        let groups = {};
        for (let c of comics) {
          let groupName = c.subTitle || "未分类";
          if (!groups[groupName]) groups[groupName] = [];
          groups[groupName].push(c);
        }
        return Object.keys(groups).length > 0 ? groups : { 全部书单: [] };
      },
    },
  ];

  search = {
    optionList: [
      {
        label: "排序",
        type: "select",
        options: [
          "default-默认顺序",
          "reverse-倒序排列",
          "title_asc-标题名称 (A-Z)",
        ],
        default: "default",
      },
    ],
    load: async (keyword, options, page) => {
      let all = await this.fetchAllComics(false);
      let q = String(keyword || "").trim().toLowerCase();
      let filtered = q
        ? all.filter(
            (c) =>
              c.title.toLowerCase().includes(q) ||
              (c.subTitle && c.subTitle.toLowerCase().includes(q))
          )
        : all;

      let sortMode = Array.isArray(options) && options[0] ? options[0] : "default";
      if (sortMode === "reverse") {
        filtered = [...filtered].reverse();
      } else if (sortMode === "title_asc") {
        filtered = [...filtered].sort((a, b) => a.title.localeCompare(b.title, "zh-CN"));
      }

      return {
        comics: filtered,
        maxPage: 1,
      };
    },
  };

  comic = {
    loadInfo: async (id) => {
      let safeId = String(id ?? "");
      let all = await this.fetchAllComics(false);
      let target =
        all.find((c) => c.id === safeId) ||
        new Comic({
          id: safeId,
          title: safeId || "未命名",
          subTitle: "",
          cover: "",
          tags: [],
          description: "",
        });

      let res = await Network.get(`${this.baseUrl}/chapters/${encodeURIComponent(safeId)}`);
      if (res.status !== 200) {
        throw `获取章节失败: HTTP ${res.status}`;
      }
      let array = JSON.parse(res.body);

      let chapters = {};
      for (let obj of Array.isArray(array) ? array : []) {
        let epKey = String((obj && obj.id) ?? "");
        if (epKey) {
          chapters[epKey] = String((obj && obj.name) ?? epKey);
        }
      }

      let tags = {};
      if (target.subTitle) {
        tags["来源"] = [target.subTitle];
      }

      return new ComicDetails({
        title: String(target.title || "未命名"),
        subTitle: String(target.subTitle || ""),
        cover: String(target.cover || ""),
        description: "",
        tags: tags,
        chapters: chapters,
      });
    },

    loadEp: async (comicId, epId) => {
      let safeEpId = String(epId ?? "");
      let res = await Network.get(`${this.baseUrl}/pages/${encodeURIComponent(safeEpId)}`);
      if (res.status !== 200) {
        throw `获取页面失败: HTTP ${res.status}`;
      }
      let array = JSON.parse(res.body);
      let images = (Array.isArray(array) ? array : [])
        .filter((p) => p !== null && p !== undefined && String(p).trim() !== "")
        .map((imgPath) => this.fixUrl(imgPath));
      return {
        images: images,
      };
    },

    // 关键拦截：封面下载前强制还原 %3F -> ? 和 %3D -> =
    onThumbnailLoad: (url) => {
      return {
        url: this.fixUrl(url),
      };
    },

    // 关键拦截：正文图片下载前强制还原 %3F -> ? 和 %3D -> =
    onImageLoad: async (url, comicId, epId) => {
      return {
        url: this.fixUrl(url),
      };
    },
  };
}
