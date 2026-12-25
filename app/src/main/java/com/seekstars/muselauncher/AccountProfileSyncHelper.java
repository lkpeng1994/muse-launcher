package com.seekstars.muselauncher;

import org.json.JSONObject;

import java.util.regex.Pattern;

/** 由用户主动发起，从当前 Muse 页面同步角色资料。 */
final class AccountProfileSyncHelper {
    private AccountProfileSyncHelper() {}
    public static final class SyncedProfile {
        public final String name;
        public final String avatarDataUrl;

        public SyncedProfile(String name, String avatarDataUrl) {
            this.name = name == null ? "" : name.trim();
            this.avatarDataUrl = avatarDataUrl == null ? "" : avatarDataUrl.trim();
        }

        public boolean hasAnyData() {
            return !name.isEmpty() || !avatarDataUrl.isEmpty();
        }
    }

    private static final Pattern RE_STATUS_NOISE = Pattern.compile(
            "(?:空闲中?|正在预热|预热中|思考中|努力工作中|工作中|生成中|连接中|已连接|在线|离线|"
                    + "\\bidle\\b|warming\\s*up|\\bthinking\\b|\\bworking\\b|\\bgenerating\\b|\\bconnecting\\b|\\bonline\\b|\\boffline\\b)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern RE_BAD_PROFILE_NAME = Pattern.compile(
            "^(?:muse|meta|meta\\s*ai|meta\\s*账户|meta\\s*account|通用|设置|settings|general|chat|聊天|免费版|free|pro|plus|upgrade|升级|登录|sign\\s*in|log\\s*in|you|你)$",
            Pattern.CASE_INSENSITIVE);

    /** 清洗从 Muse 顶部角色胶囊提取到的名称：剥离「空闲中/正在预热」等状态词与图标符号，默认名 "Muse" 返回空串避免覆盖用户备注名。 */
    public static String sanitizeOnlineProfileName(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String s = RE_STATUS_NOISE.matcher(raw).replaceAll(" ");
        s = s.replaceAll("[\\u2600-\\u27BF\\u2B00-\\u2BFF\\uFE0F•●·⚡☀]+", " ");
        s = s.replaceAll("\\s+", " ").trim();
        if (s.isEmpty() || s.length() > 24) return "";
        if (s.matches("^\\d+[:：]\\d+$")) return "";
        if (RE_BAD_PROFILE_NAME.matcher(s).matches()) return "";
        if (s.length() > 16) s = s.substring(0, 16);
        return s;
    }

    public static SyncedProfile parseProfileSyncJson(String rawJson) {
        if (rawJson == null || rawJson.trim().isEmpty()) return null;
        try {
            JSONObject obj = new JSONObject(rawJson);
            String name = sanitizeOnlineProfileName(obj.optString("name", ""));
            String avatar = obj.optString("avatarDataUrl", "").trim();
            if (!avatar.startsWith("data:image/")) avatar = "";
            return new SyncedProfile(name, avatar);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 用户主动点击「同步头像与名称」后执行的在线信息抓取脚本：
     * 1. 优先抓取对话页顶部中央的 Muse 角色（Hatch）头像（支持 img / blob: / canvas / video）与自定义角色名（如 Kavi）；
     * 2. 兼容旁聊/过渡态：若顶部无可见头像，回退查找 DOM 中仍挂载的同源 blob: 角色图；
     * 3. 内置最多 4 秒自动轮询等待，解决刚切号/水合期间图片尚未渲染完成导致的误报。
     */
    public static String buildExtractOnlineProfileScript(String requestId) {
        return "(function(){'use strict';"
                + "function send(name,avatarDataUrl){try{if(window.MusePool&&typeof window.MusePool.onProfileSync==='function'){window.MusePool.onProfileSync(JSON.stringify({requestId:" + JSONObject.quote(requestId) + ",name:String(name||'').trim(),avatarDataUrl:String(avatarDataUrl||'')}));}}catch(e){}}"
                + "function cleanCandidateName(raw){"
                + "  if(!raw)return '';"
                + "  return String(raw)"
                + "    .replace(/(?:空闲中?|正在预热|预热中|思考中|努力工作中|工作中|生成中|连接中|已连接|在线|离线|\\bidle\\b|warming\\s*up|\\bthinking\\b|\\bworking\\b|\\bgenerating\\b|\\bconnecting\\b|\\bonline\\b|\\boffline\\b)/gi,' ')"
                + "    .replace(/[\\u2600-\\u27BF\\u2B00-\\u2BFF\\uFE0F•●·⚡☀]+/g,' ')"
                + "    .replace(/\\s+/g,' ').trim();"
                + "}"
                + "function isBadName(n){"
                + "  var s=cleanCandidateName(n);"
                + "  if(s.length<1||s.length>24)return true;"
                + "  if(/^\\d+[:：]\\d+$/.test(s))return true;"
                + "  return /^(muse|meta|meta\\s*ai|meta\\s*账户|meta\\s*account|通用|设置|settings|general|chat|聊天|免费版|free|pro|plus|upgrade|升级|登录|sign\\s*in|log\\s*in|you|你)$/i.test(s);"
                + "}"
                + "function isBadImg(u){"
                + "  if(!u)return true;var s=String(u);"
                + "  return s.indexOf('data:image/svg')===0||s.indexOf('favicon')!==-1;"
                + "}"
                + "function isSquareLike(w,h){if(!w||!h)return false;var r=Math.max(w/h,h/w);return r<=1.5;}"
                + "function findCompanionMedia(){"
                + "  var vw=window.innerWidth||390;"
                + "  var els=document.querySelectorAll('img,video,canvas');"
                + "  var best=null,bestScore=-1,hiddenBlob=null;"
                + "  for(var i=0;i<els.length;i++){"
                + "    var el=els[i],tag=el.tagName;"
                + "    var src=(tag==='IMG')?(el.currentSrc||el.src||''):'';"
                + "    if(tag==='IMG'){if(!src||isBadImg(src))continue;}"
                + "    if(tag==='VIDEO'&&(el.readyState<2||el.videoWidth<24||el.videoHeight<24))continue;"
                + "    if(tag==='CANVAS'&&(el.width<24||el.height<24))continue;"
                + "    if(el.closest&&el.closest('[data-message-item],[data-message-role],[data-message-author-role],#hatch-chat-scroll,[data-testid=\"chat-scroll\"]'))continue;"
                + "    var r=el.getBoundingClientRect();"
                + "    if(tag==='IMG'&&src.startsWith('blob:'+location.origin+'/')&&el.naturalWidth>=24&&el.naturalHeight>=24&&isSquareLike(el.naturalWidth,el.naturalHeight)&&!hiddenBlob&&el.closest('header,[role=banner]')){hiddenBlob=el;}"
                + "    if(!r||r.width<24||r.height<24||r.width>200||r.height>200)continue;"
                + "    if(!isSquareLike(r.width,r.height))continue;"
                + "    var cx=r.left+r.width/2;"
                + "    var nearTop=r.top>=-10&&r.top<260;"
                + "    var nearCenter=Math.abs(cx-vw/2)<vw*0.32;"
                + "    if(!nearTop||!nearCenter)continue;"
                + "    var isBlob=(tag==='IMG'&&src.indexOf('blob:')===0);"
                + "    var score=(isBlob?25:(tag==='IMG'?10:5))+(r.width>=36&&r.width<=130?15:0);"
                + "    if(score>bestScore){bestScore=score;best=el;}"
                + "  }"
                + "  return best||hiddenBlob;"
                + "}"
                + "function extractCompanionNameNear(el){"
                + "  if(!el)return '';"
                + "  var alt=cleanCandidateName((el.getAttribute&&el.getAttribute('alt'))||'');"
                + "  if(alt&&!isBadName(alt)&&!/avatar|profile|头像/i.test(alt))return alt;"
                + "  var ar=el.getBoundingClientRect();"
                + "  var cur=el.parentElement;"
                + "  for(var depth=0;depth<5&&cur&&cur!==document.body;depth++){"
                + "    var cr=cur.getBoundingClientRect();"
                + "    if(cr&&cr.width>0&&cr.width<=280&&cr.height<=240){"
                + "      var leaves=cur.querySelectorAll('span,div,p,strong,b,h1,h2,h3');"
                + "      for(var lj=0;lj<leaves.length;lj++){"
                + "        if(leaves[lj].children&&leaves[lj].children.length>0)continue;"
                + "        var lc=cleanCandidateName(leaves[lj].textContent||'');"
                + "        if(lc&&!isBadName(lc))return lc;"
                + "      }"
                + "      var lines=(cur.innerText||'').split(/\\r?\\n+/);"
                + "      for(var li=0;li<lines.length;li++){"
                + "        var cand=cleanCandidateName(lines[li]);"
                + "        if(cand&&!isBadName(cand))return cand;"
                + "      }"
                + "    }"
                + "    cur=cur.parentElement;"
                + "  }"
                + "  if(ar&&ar.width>0){"
                + "    var acx=ar.left+ar.width/2;"
                + "    var nodes=document.querySelectorAll('span,div,p,button,h1,h2,h3');"
                + "    for(var ei=0;ei<nodes.length;ei++){"
                + "      var nd=nodes[ei];if(nd.children&&nd.children.length>2)continue;"
                + "      if(nd.closest&&nd.closest('[data-message-item=\"true\"]'))continue;"
                + "      var er=nd.getBoundingClientRect();"
                + "      if(!er||er.width<8||er.height<8||er.height>44||er.width>220)continue;"
                + "      var ecx=er.left+er.width/2;"
                + "      if(Math.abs(ecx-acx)>90)continue;"
                + "      if(er.top<ar.top||er.top>ar.bottom+54)continue;"
                + "      var lines2=(nd.innerText||'').split(/\\r?\\n+/);"
                + "      for(var j=0;j<lines2.length;j++){"
                + "        var c2=cleanCandidateName(lines2[j]);"
                + "        if(c2&&!isBadName(c2))return c2;"
                + "      }"
                + "    }"
                + "  }"
                + "  return '';"
                + "}"
                + "function toPngDataUrlFromEl(el){"
                + "  try{"
                + "    var tag=el.tagName;"
                + "    var w=tag==='IMG'?(el.naturalWidth||el.width||0):(tag==='VIDEO'?el.videoWidth:el.width);"
                + "    var h=tag==='IMG'?(el.naturalHeight||el.height||0):(tag==='VIDEO'?el.videoHeight:el.height);"
                + "    if(w<16||h<16)return '';"
                + "    var side=Math.min(w,h);"
                + "    var sx=Math.max(0,Math.floor((w-side)/2));"
                + "    var sy=Math.max(0,Math.floor((h-side)/4));"
                + "    var sz=Math.min(256,side);"
                + "    var c=document.createElement('canvas');c.width=sz;c.height=sz;"
                + "    var ctx=c.getContext('2d');"
                + "    ctx.drawImage(el,sx,sy,side,side,0,0,sz,sz);"
                + "    var px=ctx.getImageData(Math.floor(sz/2),Math.floor(sz/2),1,1).data;"
                + "    var px2=ctx.getImageData(Math.floor(sz/3),Math.floor(sz/3),1,1).data;"
                + "    if(tag==='CANVAS'&&px[3]===0&&px2[3]===0)return '';"
                + "    return c.toDataURL('image/png');"
                + "  }catch(e){return '';}"
                + "}"
                + "function blobToDataUrl(blob){return new Promise(function(res){try{var r=new FileReader();r.onloadend=function(){res(String(r.result||''));};r.onerror=function(){res('');};r.readAsDataURL(blob);}catch(e){res('');}});}"
                + "async function attemptOnce(){"
                + "  var el=findCompanionMedia();"
                + "  if(!el)return null;"
                + "  var name=extractCompanionNameNear(el);"
                + "  var dataUrl=toPngDataUrlFromEl(el);"
                + "  if(!dataUrl&&el.tagName==='IMG'){"
                + "    var src=el.currentSrc||el.src||'';"
                + "    if(src){try{var resp=await fetch(src,{credentials:'include'});if(resp&&resp.ok){var b=await resp.blob();if(b&&b.size>0&&b.size<4*1024*1024){var du=await blobToDataUrl(b);if(du.indexOf('data:image/')===0)dataUrl=du;}}}catch(e){}}"
                + "  }"
                + "  if(dataUrl||name)return {name:name,dataUrl:dataUrl};"
                + "  return null;"
                + "}"
                + "(async function(){"
                + "  for(var tries=0;tries<9;tries++){"
                + "    var res=await attemptOnce();"
                + "    if(res){send(res.name,res.dataUrl);return;}"
                + "    if(tries<8)await new Promise(function(r){setTimeout(r,450);});"
                + "  }"
                + "  send('','');"
                + "})();})();";
    }
}
