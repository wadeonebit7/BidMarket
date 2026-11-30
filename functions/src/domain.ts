/** Reglas de subasta utilizadas por las transacciones del servidor. */
export type Publication = {
  id: string; seller: string; title: string; description: string; price: number;
  condition: string; location: string; category: number; mode: string; status: string;
  version: number; createdAt: number; updatedAt: number; photos: {path: string; url: string}[];
  start: number; end: number; auctionStatus: string; amount: number; leader: string;
  winner: string; closedAt: number; lat?: number; lon?: number;
};
export function settle(p: Publication, now: number): boolean {
  if (p.mode !== 'SUBASTA' || ['FINALIZADA', 'SIN_OFERTAS', 'CANCELADA'].includes(p.auctionStatus)) return false;
  if (now < p.end) {
    if (now >= p.start && p.auctionStatus === 'PROGRAMADA') {
      p.auctionStatus = 'ACTIVA'; p.updatedAt = now; p.version++; return true;
    }
    return false;
  }
  p.auctionStatus = p.leader ? 'FINALIZADA' : 'SIN_OFERTAS';
  p.winner = p.leader || ''; p.closedAt = now;
  p.status = p.leader ? 'Vendido' : 'Pausado'; p.updatedAt = now; p.version++;
  return true;
}
export function bid(p: Publication, uid: string, amount: number, now: number): void {
  if (p.mode !== 'SUBASTA' || p.status !== 'Activo' || !['ACTIVA', 'PROGRAMADA'].includes(p.auctionStatus)
      || now < p.start || now >= p.end) throw new Error('La subasta no está disponible');
  if (uid === p.seller) throw new Error('No puedes ofertar en tu publicación');
  if (uid === p.leader) throw new Error('Ya tienes la oferta ganadora');
  if (!Number.isSafeInteger(amount) || amount < p.price || amount <= p.amount || amount > 1e12)
    throw new Error('La oferta debe superar el monto actual y alcanzar el precio inicial');
  p.amount = amount; p.leader = uid; p.auctionStatus = 'ACTIVA'; p.version++; p.updatedAt = now;
}
