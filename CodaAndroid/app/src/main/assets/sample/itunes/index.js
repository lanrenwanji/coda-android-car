// Sample Coda plugin: iTunes Search API, 30 second previews only.
// Mirrors the "hello-music" sample from the PluginSDK guide so a fresh install
// has something to search and play while the user looks for a real plugin.

module.exports.activate = function (coda) {
  const API = 'https://itunes.apple.com';

  function error(code, message) {
    return coda.sources.error(code, message);
  }

  async function call(path, params) {
    const query = new URLSearchParams();
    Object.keys(params).forEach(function (key) {
      if (params[key] !== undefined && params[key] !== null && params[key] !== '') {
        query.set(key, String(params[key]));
      }
    });
    const response = await coda.net.fetch(API + path + '?' + query.toString(), {
      headers: { 'Accept': 'application/json' },
    });
    if (!response.ok) {
      throw error('network', 'iTunes 返回 ' + response.status);
    }
    return await response.json();
  }

  function artwork(url) {
    if (!url) return undefined;
    return String(url).replace(/\/\d+x\d+bb\.(jpg|png)$/, '/600x600bb.$1');
  }

  function isoDuration(trackTimeMillis) {
    const ms = Number(trackTimeMillis);
    return isFinite(ms) && ms > 0 ? ms : 0;
  }

  function toSong(track) {
    return {
      id: String(track.trackId),
      title: track.trackName,
      artists: [{ id: String(track.artistId), name: track.artistName }],
      album: { id: String(track.collectionId), name: track.collectionName },
      durationMs: isoDuration(track.trackTimeMillis),
      coverUrl: artwork(track.artworkUrl100),
      data: {
        preview: track.previewUrl,
        trackId: track.trackId,
        collectionId: track.collectionId,
      },
    };
  }

  function toAlbum(track) {
    return {
      id: String(track.collectionId),
      title: track.collectionName,
      artists: [{ id: String(track.artistId), name: track.artistName }],
      coverUrl: artwork(track.artworkUrl100),
      trackCount: Number(track.trackCount) || 0,
      releaseDate: track.releaseDate ? Date.parse(track.releaseDate) : 0,
      data: { collectionId: track.collectionId },
    };
  }

  function toArtist(track) {
    return {
      id: String(track.artistId),
      name: track.artistName,
      coverUrl: artwork(track.artworkUrl100),
      data: { artistId: track.artistId },
    };
  }

  coda.sources.register({
    id: 'itunes',
    capabilities: {
      'search@1': {
        async searchSongs(keyword, limit, offset) {
          const size = Math.min(Math.max(Number(limit) || 30, 1), 200);
          const data = await call('/search', {
            term: keyword,
            entity: 'song',
            limit: size,
            offset: Number(offset) || 0,
          });
          const items = (data.results || []).filter(function (item) {
            return item.wrapperType === 'track' && item.kind === 'song' && item.previewUrl;
          }).map(toSong);
          return {
            items: items,
            total: Number(data.resultCount) || items.length,
            hasMore: (Number(data.resultCount) || 0) >= size,
          };
        },

        async searchAlbums(keyword, limit, offset) {
          const size = Math.min(Math.max(Number(limit) || 30, 1), 200);
          const data = await call('/search', {
            term: keyword,
            entity: 'album',
            limit: size,
            offset: Number(offset) || 0,
          });
          const items = (data.results || []).filter(function (item) {
            return item.wrapperType === 'collection' && item.collectionType === 'Album';
          }).map(toAlbum);
          return {
            items: items,
            total: Number(data.resultCount) || items.length,
            hasMore: (Number(data.resultCount) || 0) >= size,
          };
        },

        async searchArtists(keyword, limit, offset) {
          const size = Math.min(Math.max(Number(limit) || 30, 1), 200);
          const data = await call('/search', {
            term: keyword,
            entity: 'musicArtist',
            limit: size,
            offset: Number(offset) || 0,
          });
          const items = (data.results || []).filter(function (item) {
            return item.wrapperType === 'artist';
          }).map(toArtist);
          return {
            items: items,
            total: Number(data.resultCount) || items.length,
            hasMore: (Number(data.resultCount) || 0) >= size,
          };
        },

        async suggestions(keyword, limit) {
          if (!keyword) return [];
          const data = await call('/search', {
            term: keyword,
            entity: 'song',
            limit: Math.min(Number(limit) || 8, 12),
          });
          const seen = {};
          const words = [];
          (data.results || []).forEach(function (item) {
            const name = item.artistName;
            if (name && !seen[name]) {
              seen[name] = true;
              words.push(name);
            }
          });
          return words;
        },
      },

      'playback.audio@1': {
        qualities: ['standard'],

        async getAudioSource(song) {
          const preview = song && song.data ? song.data.preview : null;
          if (!preview) {
            throw error('no-stream', '这首歌没有试听片段');
          }
          return {
            url: preview,
            quality: 'standard',
            format: 'm4a',
            bitrate: 256000,
          };
        },
      },
    },
  });
};
