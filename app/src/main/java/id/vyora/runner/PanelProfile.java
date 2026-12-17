package id.vyora.runner;

/** Serializable metadata only: never accepts a credential. */
final class PanelProfile {
    final String label;final PanelEndpoint endpoint;
    PanelProfile(String label,PanelEndpoint endpoint){
        String clean=label==null?"":label.trim();
        if(clean.isEmpty()||clean.length()>60||clean.codePoints().anyMatch(Character::isISOControl)||
            clean.matches("(?i).*(ptlc_|ptla_)[A-Za-z0-9_-]{15,}.*"))
            throw new IllegalArgumentException("Nama profil 1–60 karakter, bukan API Key.");
        this.label=clean;this.endpoint=endpoint;
    }
    String display(){return label+"\n"+endpoint.origin+" · "+endpoint.server;}
    boolean same(PanelProfile p){return endpoint.origin.equals(p.endpoint.origin)&&endpoint.server.equals(p.endpoint.server);}
}
