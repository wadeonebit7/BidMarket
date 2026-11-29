package com.example.bidmarket;

import com.example.bidmarket.repositories.PermisosPublicacion;
import org.junit.Test;
import static org.junit.Assert.*;

public class PermisosPublicacionTest {
    private PermisosPublicacion permisos(boolean propietario, String estado,
            String modalidad, String subasta, long ahora, boolean pendiente,
            boolean pujas, int comprador, boolean esComprador) {
        return new PermisosPublicacion(true, propietario, estado, modalidad,
                subasta, 100, 200, ahora, pendiente, pujas, comprador, esComprador);
    }

    @Test public void ventaActiva_permiteCompraPeroNoChatAntesDeConfirmacion() {
        PermisosPublicacion p=permisos(false,"Activo","VENTA",null,150,false,false,0,false);
        assertTrue(p.comprar); assertFalse(p.chat); assertFalse(p.editar); assertFalse(p.pujar);
    }
    @Test public void ventaConfirmada_chatSoloParaCompradorYVendedor() {
        assertTrue(permisos(false,"Vendido","VENTA",null,150,false,false,2,true).chat);
        assertTrue(permisos(true,"Vendido","VENTA",null,150,false,false,2,false).chat);
        assertFalse(permisos(false,"Vendido","VENTA",null,150,false,false,2,false).chat);
        assertFalse(permisos(false,"Vendido","VENTA",null,150,false,false,0,false).chat);
    }
    @Test public void subasta_exigeEstadoYPlazoParaPujar() {
        assertFalse(permisos(false,"Activo","SUBASTA","PROGRAMADA",99,false,false,0,false).pujar);
        assertTrue(permisos(false,"Activo","SUBASTA","ACTIVA",100,false,false,0,false).pujar);
        assertFalse(permisos(false,"Activo","SUBASTA","ACTIVA",200,false,false,0,false).pujar);
        assertFalse(permisos(false,"Pausado","SUBASTA","ACTIVA",150,false,false,0,false).pujar);
        assertFalse(permisos(true,"Activo","SUBASTA","ACTIVA",150,false,false,0,false).pujar);
        for(String estado:new String[]{"CANCELADA","FINALIZADA"})
            assertFalse(permisos(false,"Activo","SUBASTA",estado,150,false,false,0,false).pujar);
    }
    @Test public void adjudicacion_chatSoloConCompraYSubastaFinalizada() {
        assertTrue(permisos(false,"Vendido","SUBASTA","FINALIZADA",200,false,true,2,true).chat);
        assertFalse(permisos(false,"Vendido","SUBASTA","ACTIVA",150,false,true,2,true).chat);
        assertFalse(permisos(false,"Vendido","SUBASTA","CANCELADA",250,false,true,2,true).chat);
        assertFalse(permisos(false,"Pausado","SUBASTA","FINALIZADA",250,false,false,0,false).chat);
    }
    @Test public void propietario_controlesRespetanEstadoYSolicitudes() {
        PermisosPublicacion p=permisos(true,"Activo","VENTA",null,150,false,false,0,false);
        assertTrue(p.editar); assertTrue(p.pausar); assertTrue(p.borrar); assertFalse(p.reactivar);
        p=permisos(true,"Pausado","VENTA",null,150,false,false,0,false);
        assertTrue(p.editar); assertTrue(p.reactivar); assertFalse(p.pausar);
        for(String estado:new String[]{"Vendido","Borrado"}) {
            p=permisos(true,estado,"VENTA",null,150,false,false,0,false);
            assertFalse(p.editar); assertFalse(p.pausar); assertFalse(p.reactivar); assertFalse(p.borrar);
        }
        p=permisos(true,"Activo","VENTA",null,150,true,false,0,false);
        assertFalse(p.editar); assertFalse(p.pausar); assertFalse(p.borrar);
    }
    @Test public void subastaConPujas_noSeEditaYVencidaNoSeReactiva() {
        assertFalse(permisos(true,"Activo","SUBASTA","ACTIVA",150,false,true,0,false).editar);
        assertFalse(permisos(true,"Pausado","SUBASTA","FINALIZADA",250,false,false,0,false).reactivar);
    }
}
