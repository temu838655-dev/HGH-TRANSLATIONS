package vn.hgh;

import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

/** Only exposed to the bundled, network-isolated signaling page. All Xbox grants stay native. */
final class XboxHome {
    private final XboxLogin login;
    private final String client,access;
    private final WebView view;
    private final ExecutorService queue=Executors.newSingleThreadExecutor();
    private final Set<String> servers=new HashSet<>();
    private String region,grant,path;
    private volatile boolean closed;
    private int status;
    private static class Rejected extends IOException {
        final int code;
        Rejected(int code){this.code=code;}
    }
    XboxHome(WebView view,XboxLogin login,String client,String access){
        this.view=view;this.login=login;this.client=client;this.access=access;
    }
    @JavascriptInterface public void postMessage(String message){
        if(closed||message==null||message.length()>262144)return;
        try{queue.execute(()->handle(message));}catch(RejectedExecutionException ignored){}
    }
    private void handle(String message){
        if(closed)return;
        try{
            JSONObject request=new JSONObject(message);
            int id=request.getInt("id");
            JSONObject reply;
            status=200;
            try{
                JSONObject body=request.optJSONObject("body");
                reply=dispatch(request.getString("op"),body==null?new JSONObject():body);
            }catch(Rejected error){status=error.code;reply=new JSONObject();}
            catch(Exception error){status=502;reply=new JSONObject();}
            String encoded=JSONObject.quote(reply.toString()).replace("\u2028","\\u2028").replace("\u2029","\\u2029");
            String js="window.hghReply("+id+","+status+",JSON.parse("+encoded+"))";
            view.post(()->{if(!closed)view.evaluateJavascript(js,null);});
        }catch(Exception ignored){}
    }
    static String origin(String value)throws Exception{
        URI uri=new URI(value);
        String host=uri.getHost();
        if(!"https".equals(uri.getScheme())||host==null||!host.toLowerCase(Locale.ROOT).endsWith(".xboxlive.com")
                ||uri.getUserInfo()!=null||uri.getPort()!=-1&&uri.getPort()!=443||uri.getQuery()!=null||uri.getFragment()!=null
                ||!uri.getRawPath().matches("/?"))throw new IOException();
        return "https://"+host;
    }
    static String sessionPath(String path)throws IOException{
        if(!path.matches("/?v[0-9]+/sessions/home/[a-zA-Z0-9_-]{1,160}"))throw new IOException();
        return path.startsWith("/")?path:"/"+path;
    }
    private JSONObject http(String url,String method,String bearer,JSONObject payload)throws Exception{
        HttpsURLConnection conn=(HttpsURLConnection)new URL(url).openConnection();
        try{
            conn.setConnectTimeout(5000);conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(false);conn.setUseCaches(false);
            conn.setRequestMethod(method);conn.setRequestProperty("Accept","application/json");
            if(bearer!=null)conn.setRequestProperty("Authorization","Bearer "+bearer);
            if(conn.getURL().getHost().endsWith(".auth.xboxlive.com"))conn.setRequestProperty("x-xbl-contract-version","1");
            if("POST".equals(method)){
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type","application/json");
                byte[] data=payload==null?new byte[0]:payload.toString().getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(data.length);
                try(OutputStream out=conn.getOutputStream()){out.write(data);}
            }
            status=conn.getResponseCode();
            if(status<200||status>=300)throw new Rejected(status>0?status:502);
            if(status==204)return new JSONObject();
            try(InputStream in=conn.getInputStream()){
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                byte[] block=new byte[8192];int n;
                while((n=in.read(block))!=-1){
                    if(n+data.size()>524288)throw new IOException();
                    data.write(block,0,n);
                }
                return data.size()==0?new JSONObject():new JSONObject(data.toString("UTF-8"));
            }
        }finally{conn.disconnect();}
    }
    private String authenticate(String url,String party,JSONObject properties)throws Exception{
        return http(url,"POST",null,new JSONObject().put("Properties",properties)
                .put("RelyingParty",party).put("TokenType","JWT")).getString("Token");
    }
    private JSONObject consoles()throws Exception{
        if(path!=null)throw new Rejected(409);
        servers.clear();
        String user=authenticate("https://user.auth.xboxlive.com/user/authenticate","http://auth.xboxlive.com",
                new JSONObject().put("AuthMethod","RPS").put("RpsTicket","d="+access).put("SiteName","user.auth.xboxlive.com"));
        String xsts=authenticate("https://xsts.auth.xboxlive.com/xsts/authorize","http://gssv.xboxlive.com/",
                new JSONObject().put("SandboxId","RETAIL").put("UserTokens",new JSONArray().put(user)));
        JSONObject stream=http("https://xhome.gssv-play-prod.xboxlive.com/v2/login/user","POST",null,
                new JSONObject().put("offeringId","xhome").put("token",xsts));
        JSONArray regions=stream.getJSONObject("offeringSettings").getJSONArray("regions");
        region=null;
        for(int i=0;i<regions.length();i++){
            JSONObject item=regions.getJSONObject(i);
            if(item.optBoolean("isDefault")){region=origin(item.getString("baseUri"));break;}
        }
        if(region==null)throw new IOException();
        grant=stream.getString("gsToken");
        JSONArray list=http(region+"/v6/servers/home","GET",grant,null).getJSONArray("results");
        JSONArray safe=new JSONArray();
        for(int i=0;i<list.length();i++){
            JSONObject row=list.getJSONObject(i);
            if(!(row.opt("serverId") instanceof String))continue;
            String id=row.getString("serverId");
            if(id.isEmpty())continue;
            servers.add(id);
            safe.put(new JSONObject().put("serverId",id).put("deviceName",row.optString("deviceName","Xbox"))
                    .put("consoleType",row.optString("consoleType")));
        }
        return new JSONObject().put("results",safe);
    }
    private JSONObject dispatch(String op,JSONObject body)throws Exception{
        JSONObject empty=new JSONObject();
        if("consoles".equals(op))return consoles();
        if("start".equals(op)){
            if(path!=null)throw new Rejected(409);
            if(!(body.opt("serverId") instanceof String)||!servers.contains(body.getString("serverId")))throw new Rejected(403);
            path=sessionPath(http(region+"/v5/sessions/home/play","POST",grant,body).getString("sessionPath"));
            return empty;
        }
        if("stop".equals(op)){stop();return empty;}
        if(path==null)throw new Rejected(404);
        String base=region+path;
        switch(op){
            case "state":
                return empty.put("state",http(base+"/state","GET",grant,null).getString("state"));
            case "connect":
                String transfer=login.transfer(client);
                if(closed)throw new IOException();
                http(base+"/connect","POST",grant,new JSONObject().put("userToken",transfer));
                return empty;
            case "sdp":case "ice":
                http(base+"/"+op,"POST",grant,body);return empty;
            case "sdpResult":case "iceResult":
                JSONObject reply=http(base+(op.equals("sdpResult")?"/sdp":"/ice"),"GET",grant,null);
                if(status!=204&&!reply.isNull("exchangeResponse"))empty.put("exchangeResponse",reply.get("exchangeResponse").toString());
                return empty;
            case "keepalive":
                http(base+"/keepalive","POST",grant,null);return empty;
            default:throw new Rejected(400);
        }
    }
    private void stop()throws Exception{
        if(path==null){status=204;return;}
        try{http(region+path,"DELETE",grant,null);}
        catch(Rejected error){
            if(error.code!=404&&error.code!=410)throw error;
            status=204;
        }
        path=null;
    }
    void close(){
        closed=true;
        queue.execute(()->{try{stop();}catch(Exception ignored){}});
        queue.shutdown();
    }
}
