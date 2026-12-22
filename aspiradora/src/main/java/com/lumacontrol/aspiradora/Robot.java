package com.lumacontrol.aspiradora;

import org.json.JSONArray;

/** Mi Robot Vacuum-Mop P (viomi.vacuum.v8): commands as python-miio's ViomiVacuum sends them. */
public class Robot {
    static final String[] PROPS = {"battary_life", "run_state", "err_state", "suction_grade", "water_grade", "is_mop",
        "s_area", "s_time", "mode", "box_type", "mop_type", "v_state", "light_state", "repeat_state", "mop_route", "is_charge"};

    public static class Status {
        public int battery, state = -1, error, suction, water = 11, mopMode, area, minutes, edge, box, mopType, volume, light, repeat, route, charge;
        public boolean cleaning() { return state == 3 || state == 6 || state == 7; }
        public boolean paused() { return state == 2; }
        public boolean returning() { return state == 4; }
        public boolean docked() { return state == 5; }
        public boolean mopAttached() { return mopType != 0; }
    }

    public final Miio m;
    public Robot(Miio m) { this.m = m; }

    public Status status() throws Exception {
        Object r = m.call("get_prop", new JSONArray(PROPS));
        JSONArray a = (JSONArray) r; Status s = new Status();
        int[] v = new int[PROPS.length];
        for (int i = 0; i < PROPS.length && i < a.length(); i++) v[i] = a.optInt(i, 0);
        s.battery = v[0]; s.state = v[1]; s.error = v[2]; s.suction = v[3]; s.water = v[4]; s.mopMode = v[5];
        s.area = v[6]; s.minutes = v[7]; s.edge = v[8]; s.box = v[9]; s.mopType = v[10]; s.volume = v[11];
        s.light = v[12]; s.repeat = v[13]; s.route = v[14]; s.charge = v[15];
        return s;
    }

    public void start(int edge) throws Exception { m.call("set_mode_withroom", new JSONArray().put(edge).put(1).put(0)); }
    public void startRooms(int edge, int[] ids) throws Exception {
        JSONArray a = new JSONArray().put(edge).put(1).put(ids.length); for (int id : ids) a.put(id);
        m.call("set_mode_withroom", a);
    }
    public void pause(int edge) throws Exception { m.call("set_mode", new JSONArray().put(edge).put(2)); }
    public void stop(int edge) throws Exception { m.call("set_mode", new JSONArray().put(edge).put(0)); }
    public void home() throws Exception { m.call("set_charge", new JSONArray().put(1)); }
    public void suction(int s) throws Exception { m.call("set_suction", new JSONArray().put(s)); }
    public void water(int w) throws Exception { m.call("set_suction", new JSONArray().put(w)); }
    public void mopMode(int mode) throws Exception { m.call("set_mop", new JSONArray().put(mode)); }
    public void repeat(boolean on) throws Exception { m.call("set_repeat", new JSONArray().put(on ? 1 : 0)); }
    public void route(int r) throws Exception { m.call("set_moproute", new JSONArray().put(r)); }
    public void edge(boolean on) throws Exception { m.call("set_mode", new JSONArray().put(on ? 2 : 0)); }
    public void volume(int v) throws Exception { m.call("set_voice", new JSONArray().put(v > 0 ? 1 : 0).put(v)); }
    public void light(boolean on) throws Exception { m.call("set_light", new JSONArray().put(on)); }
    public void find() throws Exception { m.call("set_resetpos", new JSONArray().put(1)); }
    public void move(int dir) throws Exception { m.call("set_direction", new JSONArray().put(dir)); }

    /** [main brush, side brush, filter, mop] hours used. */
    public int[] consumables() throws Exception {
        JSONArray a = (JSONArray) m.call("get_consumables", null);
        int[] r = new int[4]; for (int i = 0; i < 4 && i < a.length(); i++) r[i] = a.optInt(i); return r;
    }
    static final int[] LIFE = {360, 180, 180, 180};
    static final String[] PARTS = {"Cepillo principal", "Cepillo lateral", "Filtro", "Mopa"};

    /** [enabled, startH, startM, endH, endM] */
    public int[] dnd() throws Exception {
        Object r = m.call("get_notdisturb", null);
        JSONArray a = r instanceof JSONArray ? (JSONArray) r : new JSONArray();
        if (a.length() == 1 && a.opt(0) instanceof JSONArray) a = a.getJSONArray(0);
        int[] d = {0, 22, 0, 8, 0}; for (int i = 0; i < 5 && i < a.length(); i++) d[i] = a.optInt(i, d[i]); return d;
    }
    public void setDnd(int[] d) throws Exception { m.call("set_notdisturb", new JSONArray().put(d[0]).put(d[1]).put(d[2]).put(d[3]).put(d[4])); }

    static final String[] SUCTION = {"Silencio", "Normal", "Media", "Turbo"};
    static final String[] MOP = {"Aspirar", "Aspirar y trapear", "Trapear"};
    static final String[] WATER = {"Poca", "Media", "Mucha"};

    public static String stateText(Status s) {
        if (s.error > 0 && s.error < 2000) { String e = errorText(s.error); return e != null ? e : "Error " + s.error; }
        switch (s.state) {
            case 0: return "Quieta fuera de la base";
            case 1: return "Lista";
            case 2: return "En pausa";
            case 3: return "Aspirando";
            case 4: return "Volviendo a la base";
            case 5: return s.battery >= 100 ? "En la base, cargada" : "Cargando en la base";
            case 6: return "Aspirando y trapeando";
            case 7: return "Trapeando";
            default: return "Sin datos";
        }
    }

    public static String errorText(int code) {
        switch (code) {
            case 500: return "El sensor láser no responde";
            case 501: return "Ruedas atascadas";
            case 502: return "Batería baja";
            case 503: case 528: return "Falta el depósito de polvo";
            case 508: return "Suelo desnivelado";
            case 509: return "Error en el sensor de caída";
            case 510: return "Error en el sensor de choque";
            case 511: case 512: return "No pudo volver a la base";
            case 513: return "No encuentra el camino";
            case 514: return "Se quedó atascada";
            case 515: return "Error al cargar";
            case 516: return "Temperatura de la mopa";
            case 521: case 531: return "Falta el tanque de agua";
            case 522: return "Falta la mopa";
            case 525: return "Poca agua en el tanque";
            case 527: return "Quita la mopa";
            case 529: case 530: return "Faltan la mopa y el tanque";
            default: return null;
        }
    }
}
