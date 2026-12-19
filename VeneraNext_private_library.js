class PrivateMangaLibrary extends ComicSource {
  name = "私人漫画库";
  key = "private_manga_library_bh3";
  version = "1.0.0";
  minAppVersion = "1.16.0";

  // 对应原 setupPreferenceScreen 中的服务器地址配置
  settings = {
    server_url: {
      title: "手机 A 服务器地址",
      type: "input",
      default: "http://127.0.0.1:8000",
    },
  };

  get baseUrl() {
    let url = this.loadSetting("server_url") || "http://127.0.0.1:8000";
    return url.replace(/\/+$/, "");
  }

  // 通用请求与漫画列表解析（对应原 getPopularManga）
  async fetchAllComics() {
    let res = await Network.get(`${this.baseUrl}/manga`);
    if (res.status !== 200) {
      throw `请求失败: HTTP ${res.status}`;
    }
    let array = JSON.parse(res.body);
    return array.map((obj) => {
      let coverPath = obj.cover ? String(obj.cover) : "";
      let coverUrl =
        coverPath && coverPath !== "null" ? `${this.baseUrl}${coverPath}` : "";
      return new Comic({
        id: String(obj.id),
        title: String(obj.title || ""),
        subTitle: obj.source ? String(obj.source) : "",
        cover: coverUrl,
      });
    });
  }

  // 1. 探索页：展示全部书单（对应原 getPopularManga）
  explore = [
    {
      title: "全部书单",
      type: "singlePageWithMultiPart",
      load: async () => {
        let comics = await this.fetchAllComics();
        return {
          书单: comics,
        };
      },
    },
  ];

  // 2. 搜索功能：拉取书单并在本地按标题过滤（对应原 getSearchManga）
  search = {
    optionList: [],
    load: async (keyword, options, page) => {
      let all = await this.fetchAllComics();
      let q = (keyword || "").trim().toLowerCase();
      let filtered = q
        ? all.filter((c) => c.title.toLowerCase().includes(q))
        : all;
      return {
        comics: filtered,
        maxPage: 1,
      };
    },
  };

  // 3. 详情与章节列表 + 4. 章节图片列表（对应原 getMangaUpdate 与 getPageList）
  comic = {
    loadInfo: async (id) => {
      // 原接口没有单独的单本详情接口，从 /manga 匹配基本信息，从 /chapters/{id} 获取章节
      let all = await this.fetchAllComics();
      let target = all.find((c) => c.id === id) || new Comic({ id, title: id });

      let res = await Network.get(`${this.baseUrl}/chapters/${id}`);
      if (res.status !== 200) {
        throw `获取章节失败: HTTP ${res.status}`;
      }
      let array = JSON.parse(res.body);

      // VeneraNext 章节使用 { 章节ID: "章节名称" } 的键值对象，按原代码逻辑保持正序（详情页内可随时切换正/倒序）
      let chapters = {};
      for (let obj of array) {
        chapters[String(obj.id)] = String(obj.name || "");
      }

      let tags = {};
      if (target.subTitle) {
        tags["来源"] = [target.subTitle];
      }

      return new ComicDetails({
        title: target.title,
        cover: target.cover,
        tags: tags,
        chapters: chapters,
      });
    },

    loadEp: async (comicId, epId) => {
      let res = await Network.get(`${this.baseUrl}/pages/${epId}`);
      if (res.status !== 200) {
        throw `获取页面失败: HTTP ${res.status}`;
      }
      let array = JSON.parse(res.body);
      let images = array.map((imgPath) => `${this.baseUrl}${imgPath}`);
      return {
        images: images,
      };
    },
  };
}
