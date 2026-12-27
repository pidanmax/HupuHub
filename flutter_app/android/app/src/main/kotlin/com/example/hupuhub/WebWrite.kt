package com.example.hupuhub

import org.json.JSONObject

object WebWrite {
    fun buildJs(action: String, args: Map<String, String>): String {
        return """
(function(){
  function ck(name){
    var parts=document.cookie.split(';');
    for(var i=0;i<parts.length;i++){
      var p=parts[i].trim();var eq=p.indexOf('=');
      if(eq>0&&p.substring(0,eq)===name){
        try{return decodeURIComponent(p.substring(eq+1));}
        catch(e){return p.substring(eq+1);}
      }
    }
    return '';
  }
  function thumb(){
    var parts=document.cookie.split(';');
    for(var i=0;i<parts.length;i++){
      var p=parts[i].trim();var eq=p.indexOf('=');
      if(eq>0&&p.substring(0,eq).indexOf('.thumbcache_')===0)return p.substring(eq+1);
    }
    try{
      for(var i=0;i<localStorage.length;i++){
        var k=localStorage.key(i);
        if(k&&k.indexOf('.thumbcache_')===0)return localStorage.getItem(k)||'';
      }
    }catch(e){}
    return '';
  }
  function sensorsId(){
    try{
      var raw=ck('sensorsdata2015jssdkcross');
      if(!raw)return '';
      var j=JSON.parse(raw);
      return j['${'$'}device_id']||'';
    }catch(e){return '';}
  }
  var puid=ck('ua')||(ck('u').split('|')[0]||'');
  var action=${JSONObject.quote(action)};
  var url='',body={};
  if(action==='light'||action==='cancelLight'){
    url='/pcmapi/pc/bbs/v1/reply/'+action;
    body={tid:${JSONObject.quote(args["tid"] ?: "")},pid:${JSONObject.quote(args["pid"] ?: "")},puid:puid,fid:${JSONObject.quote(args["fid"] ?: "")},
      shumei_id:ck('smidV2'),deviceid:sensorsId()};
  }else if(action==='recommend'){
    url='/pcmapi/pc/bbs/v1/thread/recommend';
    body={tid:Number(${JSONObject.quote(args["tid"] ?: "")})||0,fid:Number(${JSONObject.quote(args["fid"] ?: "")})||0,
      recommendStatus:Number(${JSONObject.quote(args["recommendStatus"] ?: "")})||0};
  }else if(action==='createReply'){
    url='/pcmapi/pc/bbs/v1/createReply';
    body={tid:Number(${JSONObject.quote(args["tid"] ?: "")})||0,fid:Number(${JSONObject.quote(args["fid"] ?: "")})||0,
      topicId:Number(${JSONObject.quote(args["topicId"] ?: "")})||0,quoteId:Number(${JSONObject.quote(args["quoteId"] ?: "")})||0,
      content:${JSONObject.quote(args["content"] ?: "")},shumeiId:thumb(),deviceid:thumb()};
  }else if(action==='createThread'){
    url='/pcmapi/pc/bbs/v1/createThread';
    body={title:${JSONObject.quote(args["title"] ?: "")},content:${JSONObject.quote(args["content"] ?: "")},
      topicId:Number(${JSONObject.quote(args["topicId"] ?: "")})||0,fid:0,
      shumeiId:thumb(),deviceid:thumb()};
  }
  var diag={sent:true,origin:location.origin,href:location.href,
    uaLen:ck('ua').length,uLen:ck('u').length,
    smidLen:ck('smidV2').length,
    shumeiLen:(body.shumei_id||body.shumeiId||'').length,
    deviceLen:(body.deviceid||'').length,
    puidLen:(body.puid||'').length,thumbLen:thumb().length};
  fetch(url,{method:'POST',credentials:'include',
    headers:{'Content-Type':'application/json'},
    body:JSON.stringify(body)})
  .then(function(r){return r.text().then(function(t){
    diag.stage='done';diag.http=r.status;diag.body=t;
    HupuBridge.postResult(JSON.stringify(diag));
  });})
  .catch(function(e){
    diag.stage='fetch_error';diag.error=String(e);
    HupuBridge.postResult(JSON.stringify(diag));
  });
})();
"""
    }
}
