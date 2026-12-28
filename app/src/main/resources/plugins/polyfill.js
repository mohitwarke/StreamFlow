(function () {
    var G = globalThis;
    if (!G.global) G.global = G;
    if (!G.window) G.window = G;
    if (!G.self) G.self = G;

    if (!G.atob) {
        G.atob = function (input) {
            var chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=';
            var str = String(input).replace(/[\t\n\f\r ]+/g, '').replace(/=+$/, '');
            if (str.length % 4 === 1) throw new Error('InvalidCharacterError');
            var output = '';
            var bc = 0, bs, buffer, idx = 0;
            while ((buffer = str.charAt(idx++))) {
                buffer = chars.indexOf(buffer);
                if (buffer === -1) continue;
                bs = bc % 4 ? bs * 64 + buffer : buffer;
                if (bc++ % 4) {
                    output += String.fromCharCode(255 & (bs >> ((-2 * bc) & 6)));
                }
            }
            return output;
        };
    }

    if (!G.btoa) {
        G.btoa = function (input) {
            var chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=';
            var str = String(input);
            var output = '';
            for (
                var block, charCode, idx = 0, map = chars;
                str.charAt(idx | 0) || (map = '=', idx % 1);
                output += map.charAt(63 & (block >> (8 - (idx % 1) * 8)))
            ) {
                charCode = str.charCodeAt(idx += 3 / 4);
                if (charCode > 0xFF) throw new Error('InvalidCharacterError');
                block = (block << 8) | charCode;
            }
            return output;
        };
    }

    function bytesToBase64(bytes) {
        var binary = '';
        for (var i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
        return G.btoa(binary);
    }

    function base64ToBytes(value) {
        var binary = G.atob(value || '');
        var bytes = new Uint8Array(binary.length);
        for (var i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
        return bytes;
    }

    if (!G.TextEncoder) {
        G.TextEncoder = function () {};
        G.TextEncoder.prototype.encode = function (str) {
            var utf8 = unescape(encodeURIComponent(String(str == null ? '' : str)));
            var out = new Uint8Array(utf8.length);
            for (var i = 0; i < utf8.length; i++) out[i] = utf8.charCodeAt(i);
            return out;
        };
    }

    if (!G.TextDecoder) {
        G.TextDecoder = function () {};
        G.TextDecoder.prototype.decode = function (buf) {
            if (!buf) return '';
            var bytes = buf instanceof Uint8Array ? buf : new Uint8Array(buf);
            var binary = '';
            for (var i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]);
            try {
                return decodeURIComponent(escape(binary));
            } catch (e) {
                return binary;
            }
        };
    }

    G.Headers = G.Headers || function (init) {
        this._map = {};
        var self = this;
        if (init && typeof init === 'object') {
            if (init instanceof G.Headers) {
                Object.keys(init._map).forEach(function (k) { self._map[k] = init._map[k]; });
            } else if (Array.isArray(init)) {
                init.forEach(function (pair) { self.append(pair[0], pair[1]); });
            } else {
                Object.keys(init).forEach(function (k) { self.set(k, init[k]); });
            }
        }
    };
    G.Headers.prototype.get = function (name) {
        var key = String(name).toLowerCase();
        return Object.prototype.hasOwnProperty.call(this._map, key) ? this._map[key] : null;
    };
    G.Headers.prototype.set = function (name, value) { this._map[String(name).toLowerCase()] = String(value); };
    G.Headers.prototype.append = function (name, value) {
        var key = String(name).toLowerCase();
        this._map[key] = this._map[key] ? this._map[key] + ', ' + String(value) : String(value);
    };
    G.Headers.prototype.has = function (name) { return Object.prototype.hasOwnProperty.call(this._map, String(name).toLowerCase()); };
    G.Headers.prototype.delete = function (name) { delete this._map[String(name).toLowerCase()]; };
    G.Headers.prototype.forEach = function (cb) {
        var self = this;
        Object.keys(this._map).forEach(function (k) { cb(self._map[k], k, self); });
    };

    function normalizeHeaders(headers) {
        var out = {};
        if (!headers) return out;
        if (headers instanceof G.Headers) {
            Object.keys(headers._map).forEach(function (k) { out[k] = headers._map[k]; });
        } else if (Array.isArray(headers)) {
            headers.forEach(function (pair) { out[String(pair[0])] = String(pair[1]); });
        } else if (typeof headers.forEach === 'function') {
            headers.forEach(function (value, key) { out[String(key)] = String(value); });
        } else if (typeof headers === 'object') {
            Object.keys(headers).forEach(function (k) { out[k] = String(headers[k]); });
        }
        return out;
    }

    function normalizeBody(body) {
        if (body === undefined || body === null) return { kind: 'none', value: '' };
        if (typeof body === 'string') return { kind: 'text', value: body };
        if (body instanceof Uint8Array) return { kind: 'base64', value: bytesToBase64(body) };
        if (typeof ArrayBuffer !== 'undefined' && body instanceof ArrayBuffer) {
            return { kind: 'base64', value: bytesToBase64(new Uint8Array(body)) };
        }
        if (typeof ArrayBuffer !== 'undefined' && typeof ArrayBuffer.isView === 'function' && ArrayBuffer.isView(body)) {
            return { kind: 'base64', value: bytesToBase64(new Uint8Array(body.buffer, body.byteOffset, body.byteLength)) };
        }
        return { kind: 'text', value: String(body) };
    }

    G.fetch = async function (url, options) {
        options = options || {};
        var method = String(options.method || 'GET').toUpperCase();
        var headers = normalizeHeaders(options.headers);
        if (!headers['User-Agent'] && !headers['user-agent']) {
            headers['User-Agent'] = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36';
        }
        var body = normalizeBody(options.body);
        var followRedirects = options.redirect !== 'manual';
        var signal = options.signal || null;
        if (signal && signal.aborted) {
            var preErr = new Error('The operation was aborted.');
            preErr.name = 'AbortError';
            throw preErr;
        }
        var raw = __native_fetch(url, method, JSON.stringify(headers), body.kind, body.value, followRedirects);
        var parsed = JSON.parse(raw);
        var responseBytes = base64ToBytes(parsed.bodyBase64 || '');
        if (signal && signal.aborted) {
            var postErr = new Error('The operation was aborted.');
            postErr.name = 'AbortError';
            throw postErr;
        }
        var responseHeaders = {};
        Object.keys(parsed.headers || {}).forEach(function (k) { responseHeaders[String(k).toLowerCase()] = parsed.headers[k]; });
        return {
            ok: !!parsed.ok,
            status: parsed.status,
            statusText: parsed.statusText || '',
            url: parsed.url || url,
            headers: {
                get: function (name) {
                    var key = String(name).toLowerCase();
                    return Object.prototype.hasOwnProperty.call(responseHeaders, key) ? responseHeaders[key] : null;
                },
                has: function (name) { return Object.prototype.hasOwnProperty.call(responseHeaders, String(name).toLowerCase()); }
            },
            arrayBuffer: function () {
                var copy = new Uint8Array(responseBytes.length);
                copy.set(responseBytes);
                return Promise.resolve(copy.buffer);
            },
            text: function () { return Promise.resolve(parsed.body == null ? '' : String(parsed.body)); },
            json: function () {
                try {
                    if (parsed.body === null || parsed.body === undefined || parsed.body === '') return Promise.resolve(null);
                    return Promise.resolve(JSON.parse(parsed.body));
                } catch (e) {
                    console.error('fetch.json parse error: ' + (e && e.message ? e.message : e));
                    return Promise.resolve(null);
                }
            }
        };
    };

    if (!G.AbortSignal) {
        G.AbortSignal = function () {
            this.aborted = false;
            this.reason = undefined;
            this._listeners = [];
        };
        G.AbortSignal.prototype.addEventListener = function (type, listener) {
            if (type === 'abort' && typeof listener === 'function') this._listeners.push(listener);
        };
        G.AbortSignal.prototype.removeEventListener = function (type, listener) {
            if (type !== 'abort') return;
            this._listeners = this._listeners.filter(function (l) { return l !== listener; });
        };
        G.AbortSignal.prototype.dispatchEvent = function (event) {
            if (!event || event.type !== 'abort') return true;
            for (var i = 0; i < this._listeners.length; i++) {
                try { this._listeners[i].call(this, event); } catch (e) {}
            }
            return true;
        };
    }
    if (!G.AbortController) {
        G.AbortController = function () { this.signal = new G.AbortSignal(); };
        G.AbortController.prototype.abort = function (reason) {
            if (this.signal.aborted) return;
            this.signal.aborted = true;
            this.signal.reason = reason;
            this.signal.dispatchEvent({ type: 'abort' });
        };
    }

    G.URLSearchParams = G.URLSearchParams || function (init) {
        this._params = {};
        var self = this;
        if (init && typeof init === 'object' && !Array.isArray(init)) {
            Object.keys(init).forEach(function (key) { self._params[key] = String(init[key]); });
        } else if (typeof init === 'string') {
            init.replace(/^\?/, '').split('&').forEach(function (pair) {
                if (!pair) return;
                var parts = pair.split('=');
                try {
                    if (parts[0]) self._params[decodeURIComponent(parts[0])] = decodeURIComponent(parts.slice(1).join('=') || '');
                } catch (e) {}
            });
        }
    };
    G.URLSearchParams.prototype.toString = function () {
        var self = this;
        return Object.keys(this._params).map(function (key) {
            return encodeURIComponent(key) + '=' + encodeURIComponent(self._params[key]);
        }).join('&');
    };
    G.URLSearchParams.prototype.get = function (key) {
        return Object.prototype.hasOwnProperty.call(this._params, key) ? this._params[key] : null;
    };
    G.URLSearchParams.prototype.set = function (key, value) { this._params[key] = String(value); };
    G.URLSearchParams.prototype.append = function (key, value) { this._params[key] = String(value); };
    G.URLSearchParams.prototype.has = function (key) { return Object.prototype.hasOwnProperty.call(this._params, key); };
    G.URLSearchParams.prototype.delete = function (key) { delete this._params[key]; };
    G.URLSearchParams.prototype.keys = function () { return Object.keys(this._params); };
    G.URLSearchParams.prototype.values = function () {
        var self = this;
        return Object.keys(this._params).map(function (k) { return self._params[k]; });
    };
    G.URLSearchParams.prototype.entries = function () {
        var self = this;
        return Object.keys(this._params).map(function (k) { return [k, self._params[k]]; });
    };
    G.URLSearchParams.prototype.forEach = function (callback) {
        var self = this;
        Object.keys(this._params).forEach(function (key) { callback(self._params[key], key, self); });
    };
    G.URLSearchParams.prototype.getAll = function (key) {
        return Object.prototype.hasOwnProperty.call(this._params, key) ? [this._params[key]] : [];
    };

    G.URL = G.URL || function (urlString, base) {
        var fullUrl = String(urlString);
        if (base && !/^[a-z][a-z0-9+.-]*:/i.test(fullUrl)) {
            var b = typeof base === 'string' ? base : base.href;
            if (fullUrl.charAt(0) === '/') {
                var m = b.match(/^([a-z][a-z0-9+.-]*:)\/\/[^\/]+/i);
                fullUrl = m ? m[1] + '//' + b.split('//')[1].split('/')[0] + fullUrl : fullUrl;
            } else {
                fullUrl = b.replace(/\/[^\/]*$/, '/') + fullUrl;
            }
        }
        var data = JSON.parse(__parse_url(fullUrl));
        this.href = fullUrl;
        this.protocol = data.protocol;
        this.host = data.host;
        this.hostname = data.hostname;
        this.port = data.port;
        this.pathname = data.pathname;
        this.search = data.search;
        this.hash = data.hash;
        this.origin = data.protocol + '//' + data.host;
        this.searchParams = new G.URLSearchParams(data.search || '');
    };
    G.URL.prototype.toString = function () { return this.href; };
    G.URL.prototype.get = function (key) { return this.searchParams.get(key); };

    var cheerio = {
        load: function (html) {
            var docId = __cheerio_load(String(html == null ? '' : html));
            var $ = function (selector, context) {
                if (selector && selector._elementIds) return selector;
                if (context && context._elementIds) {
                    var allIds = [];
                    for (var i = 0; i < context._elementIds.length; i++) {
                        var childIds = context._elementIds[i]
                            ? JSON.parse(__cheerio_find(docId, context._elementIds[i], String(selector)))
                            : [];
                        allIds = allIds.concat(childIds);
                    }
                    return makeWrapper(docId, allIds);
                }
                if (typeof selector === 'string') {
                    return makeWrapper(docId, JSON.parse(__cheerio_select(docId, selector)));
                }
                if (selector && typeof selector.length === 'number') {
                    return makeWrapper(docId, []);
                }
                return makeWrapper(docId, []);
            };
            $.html = function (el) {
                if (el && el._elementIds && el._elementIds.length > 0) {
                    return __cheerio_html(docId, el._elementIds[0]);
                }
                return __cheerio_html(docId, '');
            };
            $.root = function () {
                return makeWrapper(docId, JSON.parse(__cheerio_select(docId, 'html')));
            };
            return $;
        }
    };

    function makeWrapper(docId, ids) {
        var wrapper = {
            _docId: docId,
            _elementIds: ids,
            length: ids.length,
            each: function (callback) {
                for (var i = 0; i < ids.length; i++) {
                    var elWrapper = makeWrapper(docId, [ids[i]]);
                    callback.call(elWrapper, i, elWrapper);
                }
                return wrapper;
            },
            find: function (sel) {
                var allIds = [];
                for (var i = 0; i < ids.length; i++) {
                    var childIds = JSON.parse(__cheerio_find(docId, ids[i], String(sel)));
                    allIds = allIds.concat(childIds);
                }
                return makeWrapper(docId, allIds);
            },
            text: function () {
                if (ids.length === 0) return '';
                return __cheerio_text(docId, ids.join(','));
            },
            html: function () {
                if (ids.length === 0) return '';
                return __cheerio_inner_html(docId, ids[0]);
            },
            attr: function (name) {
                if (ids.length === 0) return undefined;
                var val = __cheerio_attr(docId, ids[0], String(name));
                return val === '__UNDEFINED__' ? undefined : val;
            },
            prop: function (name) { return this.attr(name); },
            val: function () {
                var value = this.attr('value');
                if (value !== undefined) return value;
                return this.text();
            },
            data: function (name) { return this.attr('data-' + String(name).replace(/[A-Z]/g, function (m) { return '-' + m.toLowerCase(); })); },
            hasClass: function (name) {
                var cls = this.attr('class');
                if (!cls) return false;
                return (' ' + cls + ' ').indexOf(' ' + name + ' ') >= 0;
            },
            first: function () { return makeWrapper(docId, ids.length > 0 ? [ids[0]] : []); },
            last: function () { return makeWrapper(docId, ids.length > 0 ? [ids[ids.length - 1]] : []); },
            next: function () {
                var nextIds = [];
                for (var i = 0; i < ids.length; i++) {
                    var nextId = __cheerio_next(docId, ids[i]);
                    if (nextId && nextId !== '__NONE__') nextIds.push(nextId);
                }
                return makeWrapper(docId, nextIds);
            },
            prev: function () {
                var prevIds = [];
                for (var i = 0; i < ids.length; i++) {
                    var prevId = __cheerio_prev(docId, ids[i]);
                    if (prevId && prevId !== '__NONE__') prevIds.push(prevId);
                }
                return makeWrapper(docId, prevIds);
            },
            eq: function (index) {
                if (index >= 0 && index < ids.length) return makeWrapper(docId, [ids[index]]);
                return makeWrapper(docId, []);
            },
            get: function (index) {
                if (typeof index === 'number') {
                    if (index >= 0 && index < ids.length) return makeWrapper(docId, [ids[index]]);
                    return undefined;
                }
                return ids.map(function (id) { return makeWrapper(docId, [id]); });
            },
            map: function (callback) {
                var results = [];
                for (var i = 0; i < ids.length; i++) {
                    var elWrapper = makeWrapper(docId, [ids[i]]);
                    var result = callback.call(elWrapper, i, elWrapper);
                    if (result !== undefined && result !== null) results.push(result);
                }
                return {
                    length: results.length,
                    get: function (index) { return typeof index === 'number' ? results[index] : results; },
                    toArray: function () { return results; }
                };
            },
            filter: function (selectorOrCallback) {
                if (typeof selectorOrCallback === 'function') {
                    var filteredIds = [];
                    for (var i = 0; i < ids.length; i++) {
                        var elWrapper = makeWrapper(docId, [ids[i]]);
                        if (selectorOrCallback.call(elWrapper, i, elWrapper)) filteredIds.push(ids[i]);
                    }
                    return makeWrapper(docId, filteredIds);
                }
                return wrapper;
            },
            children: function (sel) { return this.find(sel || '*'); },
            parent: function () { return makeWrapper(docId, []); },
            toArray: function () { return ids.map(function (id) { return makeWrapper(docId, [id]); }); }
        };
        return wrapper;
    }

    G.cheerio = cheerio;
    G.require = function (moduleName) {
        var name = String(moduleName);
        if (name === 'cheerio' || name === 'cheerio-without-node-native' || name === 'react-native-cheerio') return G.cheerio;
        if (name === 'crypto-js') {
            if (G.CryptoJS) return G.CryptoJS;
            throw new Error("Module 'crypto-js' failed to load");
        }
        throw new Error("Module '" + name + "' is not available");
    };

    function makeWord(alg, value) {
        var hex = __native_hash(alg, String(value), 'hex');
        var b64 = __native_hash(alg, String(value), 'base64');
        return {
            _hex: hex,
            _b64: b64,
            toString: function () { return hex; },
            toUpperCase: function () { return hex.toUpperCase(); }
        };
    }
    if (!G.CryptoJS) {
        G.CryptoJS = {
            MD5: function (v) { return makeWord('md5', v); },
            SHA1: function (v) { return makeWord('sha1', v); },
            SHA256: function (v) { return makeWord('sha256', v); },
            enc: {
                Hex: {
                    stringify: function (word) { return word && word._hex ? word._hex : __native_hash('none', String(word && word.toString ? word.toString() : word), 'hex'); }
                },
                Base64: {
                    stringify: function (word) {
                        if (word && word._b64) return word._b64;
                        if (typeof word === 'string') return G.btoa(word);
                        if (word && word.toString) return G.btoa(word.toString());
                        return '';
                    },
                    parse: function (b64) {
                        var bin = G.atob(String(b64 || ''));
                        return { toString: function () { return bin; } };
                    }
                },
                Utf8: {
                    parse: function (str) { return { toString: function () { return String(str); } }; },
                    stringify: function (word) { return word && word.toString ? word.toString() : String(word); }
                }
            }
        };
    }

    if (!Array.prototype.flat) {
        Array.prototype.flat = function (depth) {
            depth = depth === undefined ? 1 : Math.floor(depth);
            if (depth < 1) return Array.prototype.slice.call(this);
            return (function flatten(arr, d) {
                return d > 0
                    ? arr.reduce(function (acc, val) { return acc.concat(Array.isArray(val) ? flatten(val, d - 1) : val); }, [])
                    : arr.slice();
            })(this, depth);
        };
    }
    if (!Array.prototype.flatMap) {
        Array.prototype.flatMap = function (callback, thisArg) {
            return this.map(function (item, index) { return callback.call(thisArg, item, index, this); }, this).flat(1);
        };
    }
    if (!String.prototype.replaceAll) {
        String.prototype.replaceAll = function (search, replacement) {
            if (search instanceof RegExp) return this.replace(search, replacement);
            return this.split(String(search)).join(String(replacement));
        };
    }
    if (!Object.fromEntries) {
        Object.fromEntries = function (entries) {
            var out = {};
            if (!entries) return out;
            var list = typeof entries.entries === 'function' ? entries.entries() : entries;
            if (typeof list[Symbol.iterator] === 'function') {
                var it = list[Symbol.iterator]();
                while (true) {
                    var step = it.next();
                    if (step.done) break;
                    if (step.value && step.value.length >= 2) out[String(step.value[0])] = step.value[1];
                }
            } else if (Array.isArray(list)) {
                list.forEach(function (pair) { if (pair && pair.length >= 2) out[String(pair[0])] = pair[1]; });
            }
            return out;
        };
    }
})();
