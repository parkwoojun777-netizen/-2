package com.multigame.launcher.cloud

/**
 * Script injected into every frame of a cell to mute or unmute its media
 * (video/audio elements and Web Audio).
 *
 * Only one cell plays sound at a time. Besides being less noisy, this keeps
 * the streams running: an unmuted video in one WebView takes Android's audio
 * focus and pauses unmuted videos in the other WebViews, while muted media
 * doesn't take audio focus.
 *
 * Only elements muted by this script are unmuted again, so a site's own mute
 * state is left alone.
 */
object SoundScript {

    const val BRIDGE = "multirun"

    fun build(muted: Boolean): String = """
(function(m){
  if (window.__mrSetMuted) { window.__mrSetMuted(m); return; }
  var muted = m, pending = false, gains = [];
  function apply(el){
    try {
      if (muted) { if (!el.muted) { el.muted = true; el.__mrMuted = true; } }
      else if (el.__mrMuted) { el.muted = false; el.__mrMuted = false; }
    } catch (e) {}
  }
  function applyAll(){
    try {
      var l = document.querySelectorAll('video,audio');
      for (var i = 0; i < l.length; i++) apply(l[i]);
    } catch (e) {}
    for (var j = 0; j < gains.length; j++) { try { gains[j].gain.value = muted ? 0 : 1; } catch (e) {} }
  }
  window.__mrSetMuted = function(v){ muted = !!v; applyAll(); };
  try {
    var P = HTMLMediaElement.prototype, play = P.play;
    P.play = function(){ apply(this); return play.apply(this, arguments); };
  } catch (e) {}
  // Web Audio (game engines such as Roblox Web Play): route everything that
  // goes to the speakers through one gain node per context and mute that.
  try {
    var AN = AudioNode.prototype, connect = AN.connect, disconnect = AN.disconnect;
    var master = function(dest){
      var ctx = dest.context;
      if (typeof OfflineAudioContext !== 'undefined' && ctx instanceof OfflineAudioContext) return null;
      var g = ctx.__mrGain;
      if (!g) {
        g = ctx.createGain();
        connect.call(g, dest);
        g.gain.value = muted ? 0 : 1;
        ctx.__mrGain = g;
        gains.push(g);
      }
      return g;
    };
    AN.connect = function(dest){
      if (dest instanceof AudioDestinationNode) {
        var g = master(dest);
        if (g && this !== g) {
          var a = Array.prototype.slice.call(arguments); a[0] = g;
          connect.apply(this, a);
          return dest;
        }
      }
      return connect.apply(this, arguments);
    };
    AN.disconnect = function(dest){
      if (dest instanceof AudioDestinationNode && dest.context.__mrGain && this !== dest.context.__mrGain) {
        var a = Array.prototype.slice.call(arguments); a[0] = dest.context.__mrGain;
        return disconnect.apply(this, a);
      }
      return disconnect.apply(this, arguments);
    };
  } catch (e) {}
  function onMedia(e){
    var t = e.target;
    if (t && (t.tagName === 'VIDEO' || t.tagName === 'AUDIO')) apply(t);
  }
  document.addEventListener('play', onMedia, true);
  document.addEventListener('playing', onMedia, true);
  document.addEventListener('volumechange', function(e){ if (muted) onMedia(e); }, true);
  try {
    new MutationObserver(function(){
      if (!muted || pending) return;
      pending = true;
      setTimeout(function(){ pending = false; applyAll(); }, 250);
    }).observe(document, { childList: true, subtree: true });
  } catch (e) {}
  try {
    if (window.$BRIDGE) {
      $BRIDGE.onmessage = function(ev){ window.__mrSetMuted(ev.data === 'mute'); };
      $BRIDGE.postMessage('hello');
    }
  } catch (e) {}
})($muted);
""".trimIndent()
}
