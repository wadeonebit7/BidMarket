package com.example.bidmarket.repositories;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

/** Reglas compartidas por las pantallas y las operaciones de persistencia. */
public final class PermisosPublicacion {
    public final boolean editar, pausar, reactivar, borrar, pujar, chat;
    public final int comprador;

    public PermisosPublicacion(boolean cuentaActiva, boolean propietario, String estado,
            String modalidad, String estadoSubasta, long inicio, long fin, long ahora,
            boolean tienePujas, int comprador, boolean esComprador, boolean lider) {
        this.comprador = comprador;
        boolean vigente = "Activo".equals(estado) || "Pausado".equals(estado);
        boolean subasta = "SUBASTA".equals(modalidad);
        boolean enPlazo = ("ACTIVA".equals(estadoSubasta) || "PROGRAMADA".equals(estadoSubasta))
                && ahora < fin;
        boolean sinOfertas = !subasta || !tienePujas;
        boolean cerrada = subasta && ("FINALIZADA".equals(estadoSubasta)
                || "SIN_OFERTAS".equals(estadoSubasta) || "CANCELADA".equals(estadoSubasta));
        editar = cuentaActiva && propietario && vigente && sinOfertas && !cerrada;
        pausar = cuentaActiva && propietario && "Activo".equals(estado) && sinOfertas && !cerrada;
        reactivar = cuentaActiva && propietario && "Pausado".equals(estado)
                && (!subasta || enPlazo);
        borrar = cuentaActiva && propietario && vigente && sinOfertas;
        pujar = cuentaActiva && !propietario && !lider && "Activo".equals(estado) && subasta
                && ("ACTIVA".equals(estadoSubasta)||"PROGRAMADA".equals(estadoSubasta)) && ahora >= inicio && ahora < fin;
        chat = cuentaActiva && (!subasta
                ? (!propietario && "Activo".equals(estado)
                    || "Vendido".equals(estado) && comprador>0 && (propietario||esComprador))
                : "Vendido".equals(estado) && comprador > 0
                && (propietario || esComprador)
                && "FINALIZADA".equals(estadoSubasta));
    }

    /** Consulta hechos dentro de la transacción del llamador, sin cambiar estados. */
    public static PermisosPublicacion consultar(SQLiteDatabase db, long id, int usuario, long ahora) {
        try (Cursor c = db.rawQuery(
                "SELECT p.vendedor_id,p.status,p.modalidad,s.status,s.inicio_ms,s.fin_ms," +
                "EXISTS(SELECT 1 FROM pujas j WHERE j.subasta_id=s.id)," +
                "COALESCE(o.comprador_id,0)," +
                "EXISTS(SELECT 1 FROM usuarios u JOIN cuentas a ON a.id=u.cuentas_id WHERE u.id=? AND a.status='ACTIVE'), " +
                "COALESCE((SELECT postor_id FROM pujas WHERE subasta_id=s.id ORDER BY monto_clp DESC LIMIT 1),0) " +
                "FROM publicaciones p LEFT JOIN subastas s ON s.publicacion_id=p.id " +
                "LEFT JOIN compras o ON o.publicacion_id=p.id AND o.status='CONFIRMADA' AND o.vendedor_id=p.vendedor_id " +
                "WHERE p.id=?", new String[]{"" + usuario, "" + id})) {
            if (!c.moveToFirst()) throw new IllegalArgumentException("Publicación inexistente");
            return new PermisosPublicacion(c.getInt(8)==1, c.getInt(0)==usuario,
                    c.getString(1), c.getString(2), c.getString(3), c.getLong(4), c.getLong(5),
                    ahora, c.getInt(6)==1, c.getInt(7), c.getInt(7)==usuario,c.getInt(9)==usuario);
        }
    }
}
