# Argos Orbis — central de narração

Upload the original `argos-thiago-21-frases.zip` here. The 21 MP3s (Amazon Polly Thiago, 48 kHz) and `thiago/manifest.json` are supplied by the account holder. Do not include AWS credentials. Build refuses to substitute another voice if the approved archive is missing. The clips are copied byte-for-byte.

## Alternative voices — credits

- Razo: Lucasllfs, [MIT model](https://huggingface.co/Lucasllfs/Razo-piper-voice).
- Miro: TigreGotico Lda, [CC BY-NC-ND 4.0](https://huggingface.co/Phoonnx/pipertts_pt-BR_miro). For non-commercial use only. Original model is used unchanged, not bundled or redistributed; no derived voice model.
- Thiago: Amazon Polly Neural, original recordings supplied by account holder.

Models are fetched solely at build time; only MP3s are shipped. All announcements play offline, at individually configured volume and speed. Replays use the same phrase, with historical status visible on the banner. No radar, satellite, infrared or voice-query narration. Size and signing guards remain mandatory.
