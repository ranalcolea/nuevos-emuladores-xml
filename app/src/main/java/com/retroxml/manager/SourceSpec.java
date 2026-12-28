package com.retroxml.manager;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Saved source contains identifiers/URLs only. Optional GitHub token is passed to the API for one download. */
public final class SourceSpec {
 public final String name,repo,ref,folder,rules,systems;
 private SourceSpec(String n,String r,String f,String d,String a,String b){name=n;repo=r;ref=f;folder=d;rules=a;systems=b;}
 static String label(String s)throws IOException{String n=s.trim();if(n.isEmpty()||n.length()>100)throw new IOException("Nombre de fuente inválido");return n;}
 public static SourceSpec github(String name,String repository,String ref,String folder)throws Exception{
    String r=repository.trim().replaceFirst("^https://github\\.com/","").replaceFirst("/$","").replaceFirst("\\.git$","");
    if(!r.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")||r.contains(".."))throw new IOException("Indica propietario/repositorio (sin /tree).");
    String b=ref.trim();if(b.length()>250||b.contains("..")||b.contains("\\")||b.matches(".*[\\s?#].*"))throw new IOException("Rama, etiqueta o commit inválido");
    String d=folder.trim().replaceAll("^/+|/+$","");if(d.contains("\\")||d.contains("..")||d.contains("?")||d.contains("#"))throw new IOException("Carpeta inválida");
    for(String x:d.split("/"))if(x.equals(".")||x.equals("..")||(!d.isEmpty()&&x.isEmpty()))throw new IOException("Carpeta inválida");
    return new SourceSpec(label(name),r,b,d,"","");
 }
 static URL publicUrl(String value)throws Exception{
    URI u=new URI(value.trim());if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getFragment()!=null||u.getRawQuery()!=null||u.getPort()!=-1)throw new IOException("Usa una URL HTTPS pública, sin credenciales, parámetros ni fragmentos.");return u.toURL();
 }
 public static SourceSpec https(String name,String r,String s)throws Exception{return new SourceSpec(label(name),"","","",publicUrl(r).toString(),publicUrl(s).toString());}
 public static SourceSpec official()throws Exception{
    String root="https://gitlab.com/es-de/emulationstation-de/-/raw/master/resources/systems/android/";
    return https("Catálogo oficial ES-DE",root+com.retroxml.manager.Config.RULES,root+com.retroxml.manager.Config.SYSTEMS);
 }
 static String segment(String value)throws Exception{return URLEncoder.encode(value,"UTF-8").replace("+","%20");}
 private String apiUrl(String filename)throws Exception{
    StringBuilder path=new StringBuilder();if(!folder.isEmpty())for(String x:folder.split("/"))path.append(segment(x)).append("/");
    return "https://api.github.com/repos/"+repo+"/contents/"+path+filename+"?ref="+segment(ref);
 }
 public boolean isGitHub(){return !repo.isEmpty();}
 public String description(){return isGitHub()?repo+" · "+(ref.isEmpty()?"rama predeterminada":ref)+(folder.isEmpty()?"":" / "+folder):rules+"\n"+systems;}
 /** Injectable transport for deterministic source-regression tests. */
 interface Fetch { String get(String path,String token,String accept)throws Exception; }
 public Config download(String token)throws Exception{return download(token,SourceSpec::request);}
 Config download(String token,Fetch fetch)throws Exception{
    if(isGitHub()){
        // HEAD resolves the repository's actual default branch, not an assumed main/master.
        // Explicit refs never fall back to another branch or revision.
        String requested=ref.isEmpty()?"HEAD":ref;
        String commit=fetch.get("https://api.github.com/repos/"+repo+"/commits/"+segment(requested),token,"application/vnd.github.sha").trim();
        if(!commit.matches("[0-9a-f]{40}"))throw new IOException("No se pudo identificar el commit de GitHub");
        SourceSpec pinned=github(name,repo,commit,folder);
        return new Config(fetch.get(pinned.apiUrl(Config.RULES),token,"application/vnd.github.raw+json"),fetch.get(pinned.apiUrl(Config.SYSTEMS),token,"application/vnd.github.raw+json"));
    }
    return new Config(fetch.get(rules,"",null),fetch.get(systems,"",null));
 }
 public static String raw(String path,String token,boolean githubRaw)throws Exception{return request(path,token,githubRaw?"application/vnd.github.raw+json":"application/vnd.github+json");}
 private static String request(String path,String token,String accept)throws Exception{
    URL url=new URL(path);boolean api=url.getProtocol().equals("https")&&url.getHost().equals("api.github.com")&&url.getPort()==-1;
    if(!url.getProtocol().equals("https")||url.getUserInfo()!=null)throw new IOException("URL no válida");
    HttpURLConnection conn=(HttpURLConnection)url.openConnection();conn.setConnectTimeout(12000);conn.setReadTimeout(18000);conn.setInstanceFollowRedirects(false);
    if(api){conn.setRequestProperty("Accept",accept==null?"application/vnd.github+json":accept);if(token!=null&&!token.trim().isEmpty())conn.setRequestProperty("Authorization","Bearer "+token.trim());conn.setRequestProperty("X-GitHub-Api-Version","2022-11-28");}
    try{int status=conn.getResponseCode();if(status!=200)throw new IOException("La fuente respondió HTTP "+status+(api&&(status==404||status==422)?". Comprueba rama, carpeta o acceso del token. Si quieres la rama predeterminada, deja el campo de rama vacío.":"."));if(conn.getContentLengthLong()>Config.LIMIT)throw new IOException("Archivo demasiado grande");return Config.read(conn.getInputStream());}finally{conn.disconnect();}
 }
}
