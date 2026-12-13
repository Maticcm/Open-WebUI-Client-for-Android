(function () {
  'use strict';

  var activeNonce = new URLSearchParams(window.location.search).get('nonce') || '';
  var activeRenderSeq = 0;
  var activeThemeKey = '';
  var hasLastGood = false;

  var BLOCKED_TAGS = new Set([
    'script', 'iframe', 'object', 'embed', 'applet',
    'meta', 'link', 'base', 'form', 'input', 'button',
    'textarea', 'select', 'audio', 'video'
  ]);

  var URL_ATTRS = new Set(['href', 'xlink:href', 'src', 'action', 'formaction']);

  function isSafeFragmentOrDataImage(value) {
    var trimmed = (value || '').trim();
    if (!trimmed) return false;
    if (trimmed.charAt(0) === '#') return true;
    return /^data:image\/(png|jpeg|jpg|gif|webp);base64,/i.test(trimmed);
  }

  function hasDisallowedCss(cssText) {
    if (!cssText) return false;
    if (/@import/i.test(cssText) || /expression\s*\(/i.test(cssText)) return true;
    var urlMatches = cssText.matchAll(/url\(\s*(['"]?)([^'")]+)\1\s*\)/gi);
    for (var match of urlMatches) {
      var target = (match[2] || '').trim();
      if (target.charAt(0) !== '#') {
        return true;
      }
    }
    if (/image-set\s*\(/i.test(cssText)) return true;
    return false;
  }

  function sanitizeCssRules(cssText) {
    if (!hasDisallowedCss(cssText)) return cssText;
    return cssText
      .replace(/@import[^;]*;?/gi, '')
      .replace(/expression\s*\([^)]*\)/gi, '')
      .replace(/url\(\s*(['"]?)([^'")]+)\1\s*\)/gi, function (full, _q, target) {
        return (target || '').trim().charAt(0) === '#' ? full : 'none';
      });
  }

  function sanitizeSvgElement(svgText) {
    var parser = new DOMParser();
    var doc = parser.parseFromString(svgText, 'image/svg+xml');
    if (doc.querySelector('parsererror')) {
      throw new Error('Malformed SVG output');
    }
    var root = doc.documentElement;
    if (!root || root.localName.toLowerCase() !== 'svg') {
      throw new Error('Expected SVG root element');
    }

    var all = [root];
    var walker = doc.createTreeWalker(root, NodeFilter.SHOW_ELEMENT);
    var node;
    while ((node = walker.nextNode())) {
      all.push(node);
    }

    for (var i = 0; i < all.length; i++) {
      var el = all[i];
      var tag = (el.localName || el.nodeName || '').toLowerCase();
      if (BLOCKED_TAGS.has(tag)) {
        if (el.parentNode) el.parentNode.removeChild(el);
        continue;
      }

      if (tag === 'style') {
        el.textContent = sanitizeCssRules(el.textContent || '');
      }

      var attrs = Array.prototype.slice.call(el.attributes || []);
      for (var j = 0; j < attrs.length; j++) {
        var attr = attrs[j];
        var attrName = (attr.name || '').toLowerCase();
        var attrVal = attr.value || '';

        if (attrName.startsWith('on')) {
          el.removeAttribute(attr.name);
          continue;
        }

        if (attrName === 'style' && hasDisallowedCss(attrVal)) {
          el.setAttribute(attr.name, sanitizeCssRules(attrVal));
          continue;
        }

        if (URL_ATTRS.has(attrName)) {
          if (tag === 'use') {
            if (!attrVal.trim().startsWith('#')) {
              el.removeAttribute(attr.name);
            }
          } else if (!isSafeFragmentOrDataImage(attrVal)) {
            el.removeAttribute(attr.name);
          }
        }
      }
    }

    return document.importNode(root, true);
  }

  function cleanupMermaidTemp(id) {
    var candidates = [id, 'd' + id, 'i' + id];
    for (var i = 0; i < candidates.length; i++) {
      var el = document.getElementById(candidates[i]);
      if (el && el.parentNode && !document.getElementById('diagram').contains(el)) {
        el.parentNode.removeChild(el);
      }
    }
  }

  function ensureInitialize(themeConfig) {
    var key = JSON.stringify(themeConfig);
    if (key === activeThemeKey) return;
    activeThemeKey = key;

    try {
      if (window.mermaid.mermaidAPI && typeof window.mermaid.mermaidAPI.reset === 'function') {
        window.mermaid.mermaidAPI.reset();
      }
    } catch (_e) {
      // Ignore reset errors on older builds.
    }

    window.mermaid.initialize({
      startOnLoad: false,
      securityLevel: 'strict',
      suppressErrorRendering: true,
      theme: 'base',
      themeVariables: themeConfig.themeVariables || {},
      flowchart: { useMaxWidth: false, htmlLabels: false },
      sequence: { useMaxWidth: false },
      gantt: { useMaxWidth: false },
      state: { useMaxWidth: false },
      er: { useMaxWidth: false },
      pie: { useMaxWidth: false },
      mindmap: { useMaxWidth: false },
      gitGraph: { useMaxWidth: false },
      timeline: { useMaxWidth: false },
      class: { useMaxWidth: false, htmlLabels: false }
    });
  }

  function measureAndFitSvg(svgEl) {
    var vb = svgEl.viewBox && svgEl.viewBox.baseVal;
    var width = vb && vb.width > 0 ? vb.width : 0;
    var height = vb && vb.height > 0 ? vb.height : 0;

    if (width <= 0 || height <= 0) {
      var attrW = parseFloat(svgEl.getAttribute('width') || '0');
      var attrH = parseFloat(svgEl.getAttribute('height') || '0');
      if (attrW > 0 && attrH > 0) {
        width = attrW;
        height = attrH;
        svgEl.setAttribute('viewBox', '0 0 ' + width + ' ' + height);
      } else if (typeof svgEl.getBBox === 'function') {
        try {
          var bbox = svgEl.getBBox();
          if (bbox && bbox.width > 0 && bbox.height > 0) {
            var pad = 8;
            width = bbox.width + pad * 2;
            height = bbox.height + pad * 2;
            svgEl.setAttribute(
              'viewBox',
              (bbox.x - pad) + ' ' + (bbox.y - pad) + ' ' + width + ' ' + height
            );
          }
        } catch (_e) {
          // Fallback dimensions handled below.
        }
      }
    }

    if (width <= 0) width = 320;
    if (height <= 0) height = 220;

    svgEl.removeAttribute('width');
    svgEl.removeAttribute('height');
    svgEl.setAttribute('width', '100%');
    svgEl.setAttribute('height', '100%');
    svgEl.setAttribute('preserveAspectRatio', 'xMidYMid meet');
    svgEl.style.maxWidth = 'min(100%, ' + Math.round(width * 1.45) + 'px)';
    svgEl.style.maxHeight = 'min(100%, ' + Math.round(height * 1.45) + 'px)';

    return { width: width, height: height };
  }

  window.setTransform = function (scale, txPx, tyPx) {
    var stage = document.getElementById('stage');
    if (!stage) return;
    var s = typeof scale === 'number' && isFinite(scale) ? scale : 1;
    var x = typeof txPx === 'number' && isFinite(txPx) ? txPx : 0;
    var y = typeof tyPx === 'number' && isFinite(tyPx) ? tyPx : 0;
    stage.style.transform = 'translate(' + x + 'px, ' + y + 'px) scale(' + s + ')';
  };

  window.setThemeBackground = function (bgCss) {
    document.documentElement.style.background = bgCss || 'transparent';
    document.body.style.background = bgCss || 'transparent';
  };

  window.initMermaidHost = function (nonce) {
    if (nonce) activeNonce = nonce;
    if (window.MermaidBridge && typeof window.MermaidBridge.onReady === 'function') {
      window.MermaidBridge.onReady(activeNonce);
    }
  };

  window.renderMermaid = async function (nonce, renderId, source, themeJson, keepLastGood) {
    if (nonce !== activeNonce) return;
    var seq = ++activeRenderSeq;
    var diagram = document.getElementById('diagram');
    var svgDomId = 'mmd_' + seq + '_' + Date.now();

    if (!keepLastGood) {
      diagram.innerHTML = '';
      hasLastGood = false;
    }

    try {
      if (!window.mermaid) {
        throw new Error('Mermaid engine unavailable');
      }
      var themeConfig = JSON.parse(themeJson || '{}');
      ensureInitialize(themeConfig);

      var rendered = await window.mermaid.render(svgDomId, source);
      if (seq !== activeRenderSeq) {
        cleanupMermaidTemp(svgDomId);
        return;
      }

      var sanitizedSvg = sanitizeSvgElement(rendered && rendered.svg ? rendered.svg : '');
      diagram.innerHTML = '';
      diagram.appendChild(sanitizedSvg);
      cleanupMermaidTemp(svgDomId);

      var dims = measureAndFitSvg(sanitizedSvg);
      hasLastGood = true;

      if (window.MermaidBridge && typeof window.MermaidBridge.onRendered === 'function') {
        window.MermaidBridge.onRendered(activeNonce, renderId, dims.width, dims.height);
      }
    } catch (err) {
      cleanupMermaidTemp(svgDomId);
      if (seq !== activeRenderSeq) return;
      if (!keepLastGood || !hasLastGood) {
        diagram.innerHTML = '';
      }
      var msg = err && err.message ? String(err.message) : String(err || 'Render failed');
      if (window.MermaidBridge && typeof window.MermaidBridge.onError === 'function') {
        window.MermaidBridge.onError(activeNonce, renderId, msg);
      }
    }
  };

  if (activeNonce && window.MermaidBridge && typeof window.MermaidBridge.onReady === 'function') {
    window.MermaidBridge.onReady(activeNonce);
  }
})();
