/* 设计稿预览脚本（ES5，浏览器与 AUI 的 Rhino 都能跑）。
 * 只做四件事：把 1920 画布缩放到窗口、整屏转场、同组互斥选中、重播与慢放。 */
(function () {
  var W = 1920;
  function fit() {
    var w = window.innerWidth || W;
    var z = w / W;
    document.documentElement.style.zoom = Math.abs(z - 1) < 0.001 ? "" : String(z);
  }
  function each(sel, fn) {
    var list = document.querySelectorAll(sel);
    for (var i = 0; i < list.length; i++) fn(list[i], i);
  }
  function wipe(next) {
    var layer = document.getElementById("wipe");
    if (!layer) { next(); return; }
    layer.className = "wipe in";
    setTimeout(next, 620);
  }
  function init() {
    fit();
    window.addEventListener("resize", fit);
    /* data-go：整屏黄色铺满后跳转 */
    each("[data-go]", function (el) {
      el.addEventListener("click", function () {
        var url = el.getAttribute("data-go");
        wipe(function () { window.location.href = url; });
      });
    });
    /* data-pick="组名"：同组互斥的 .on */
    each("[data-pick]", function (el) {
      el.addEventListener("click", function () {
        var g = el.getAttribute("data-pick");
        each('[data-pick="' + g + '"]', function (o) {
          var c = (" " + o.className + " ").replace(" on ", " ").replace(/^\s+|\s+$/g, "");
          if (o.className !== c) o.className = c;
        });
        el.className = el.className + " on";
        var show = el.getAttribute("data-show");
        if (show) {
          each('[data-view="' + g + '"]', function (v) {
            var base = (" " + v.className + " ").replace(" off ", " ").replace(/^\s+|\s+$/g, "");
            v.className = v.id === show ? base : base + " off";
          });
        }
      });
    });
    /* data-toggle：自身 .on 开关 */
    each("[data-toggle]", function (el) {
      el.addEventListener("click", function () {
        var on = (" " + el.className + " ").indexOf(" on ") >= 0;
        el.className = on ? (" " + el.className + " ").replace(" on ", " ").replace(/^\s+|\s+$/g, "") : el.className + " on";
      });
    });
    /* R 重播入场；S 切换 0.2× 慢放（仅浏览器有 getAnimations） */
    var slow = false;
    document.addEventListener("keydown", function (e) {
      var k = e.key || "";
      if (k === "r" || k === "R") window.location.reload();
      if ((k === "s" || k === "S") && document.getAnimations) {
        slow = !slow;
        var a = document.getAnimations();
        for (var i = 0; i < a.length; i++) a[i].playbackRate = slow ? 0.2 : 1;
      }
    });
    /* ?t=毫秒：把所有动画停在这一刻，用来导出分镜 */
    var m = /[?&]t=(\d+)/.exec(window.location.search || "");
    if (m && document.getAnimations) {
      var t = parseInt(m[1], 10);
      setTimeout(function () {
        var a = document.getAnimations();
        for (var i = 0; i < a.length; i++) { a[i].pause(); a[i].currentTime = t; }
      }, 0);
    }
  }
  if (document.addEventListener) document.addEventListener("DOMContentLoaded", init);
})();
