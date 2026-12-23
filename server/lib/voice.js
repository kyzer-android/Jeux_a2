'use strict';

const { AccessToken, TrackSource } = require('livekit-server-sdk');

/**
 * Appel audio pendant une partie : délivre les jetons d'accès au serveur LiveKit déjà installé pour one2one.
 * Sans les trois variables, renvoie null et le bouton n'apparaît pas dans l'app.
 */
const createVoice = ({ url, apiKey, apiSecret }) => {
  if (!url || !apiKey || !apiSecret) return null;
  const address = url.trim().replace(/\/+$/, '').replace(/^http/, 'ws');
  return {
    url: /^wss?:/.test(address) ? address : `wss://${address}`,
    token: (room, identity, name) => {
      const access = new AccessToken(apiKey, apiSecret, { identity, name, ttl: '2h' });
      // Le micro seulement : ni caméra, ni partage d'écran.
      access.addGrant({ room, roomJoin: true, canPublish: true, canPublishSources: [TrackSource.MICROPHONE], canSubscribe: true, canPublishData: false });
      return access.toJwt();
    },
  };
};

module.exports = { createVoice };
