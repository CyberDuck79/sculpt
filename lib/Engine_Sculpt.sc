// Engine_Sculpt : le moteur de sculpt.
//
//   source (lecteur de sample) ─► srcBus ─► MOSAIC ─► [ RING, DEFORM, VAST à venir ] ─► sortie
//
// Toutes les sources sortent sur srcBus : en ajouter une (looper, POLY…)
// ne change rien à la suite de la chaîne.
// Les effets travaillent sur place : chacun lit srcBus et y remet son
// résultat (ReplaceOut), dans l'ordre des synths du groupe grpFx. Un effet
// en bypass est mis en pause : il ne touche plus au bus et ne coûte rien.
// Les SynthDefs sont dans SculptDefs.sc ; ce fichier crée les synths, les
// bus et les buffers, et répond aux commandes de Lua.
Engine_Sculpt : CroneEngine {
	// un fichier est chargé en RAM, 5 min au plus
	classvar <maxSeconds = 300;
	// la bande : sa durée, et la suite enregistrée après la fin d'une prise
	classvar <tapeSeconds = 120;
	classvar <tapeTail = 0.5;
	// colonnes de la forme d'onde envoyée à Lua (largeur de l'écran)
	classvar <waveCols = 128;
	// MOSAIC : buffer circulaire de 4 s, comme sur le S4
	classvar <mosSeconds = 4;
	// nombre d'enveloppes de grain précalculées pour CONTOUR (de -1 à +1)
	classvar <contourSteps = 9;

	var srcBus, grpSrc, grpFx, grpOut, player, outSynth;
	var grpMos, grpRing, ringCtl, ringShape, ringSynth, ringArgs, ringFreqs, ringMute, ringWet = 0.5, ringSend = 0;
	var grpDef, defSynth, defArgs, defWet = 0.5;
	var grpVast, vastSynth, vastArgs;
	// les suiveurs de niveau des modulateurs FOLLOW, un par emplacement
	var grpTapSrc, grpTapOut, followers, folArgs, folFunc;
	var mosaic, mosBufs, mosPat, mosSnap, envBufs, mosFunc, mosBypassed = true, mosLocked = false;
	var buf, pos = 0, posFunc, lua;
	// la bande : son buffer, son synth, sa longueur utile, et si c'est elle
	// que lit le lecteur
	var tapeBuf, tape, monitor, posBus, tapeLen = 0, onTape = false, monOn = false, tapeFuncs;
	// ce que la bande enregistre (0 l'entrée, 1 la sortie de la chaîne), et le
	// bus qui contourne la chaîne
	var tapeSrc = 0, postBus;
	// numéro du dernier chargement demandé : un fichier lent qui arrive
	// après un autre plus récent est ignoré
	var loadId = 0;
	// ce que Lua a demandé (lecture ou arrêt), et un échange de buffer en cours
	var playing = false, swapping = false;

	*new { arg context, doneCallback;
		^super.new(context, doneCallback);
	}

	alloc {
		var s = context.server;

		// les messages vers le script Lua (osc.event)
		lua = NetAddr("127.0.0.1", 10111);
		SculptDefs.add;

		srcBus = Bus.audio(s, 2);
		// buffer vide tant qu'aucun fichier n'est chargé
		buf = Buffer.alloc(s, 4, 2);
		// MOSAIC : un buffer mono par côté (GrainBuf ne lit que du mono)
		mosBufs = 2.collect { Buffer.alloc(s, (s.sampleRate * mosSeconds).asInteger, 1) };
		envBufs = Buffer.allocConsecutive(contourSteps, s, 1024, 1);
		// le motif de PATTERN (8 notes) et la gamme de RAND PITCH (12 demi-tons)
		mosPat = Buffer.alloc(s, 8, 1);
		mosSnap = Buffer.alloc(s, 12, 1);
		s.sync;
		mosPat.setn(0, 0 ! 8);
		mosSnap.setn(0, (0..11));
		envBufs.do { |b, i|
			b.setn(0, this.contourEnv((i / (contourSteps - 1) * 2) - 1, 1024));
		};
		s.sync;

		grpSrc = Group.new(context.xg, \addToHead);
		grpFx = Group.after(grpSrc);
		grpOut = Group.after(grpFx);
		// deux points d'écoute pour les suiveurs : après la source, après la chaîne
		grpTapSrc = Group.after(grpSrc);
		grpTapOut = Group.after(grpFx);
		followers = nil ! 4;
		folArgs = { IdentityDictionary[\gain -> 1, \tone -> 0, \rise -> 0.01, \fall -> 0.2] } ! 4;
		// un groupe par étage : l'ordre de la chaîne tient même quand un
		// effet est défait et refait
		grpMos = Group.tail(grpFx);
		grpRing = Group.tail(grpFx);
		ringCtl = Bus.control(s, SculptDefs.ringBands * 4);
		grpDef = Group.tail(grpFx);
		grpVast = Group.tail(grpFx);
		vastArgs = IdentityDictionary[
			\dlyMix -> 0, \revMix -> 0, \time -> 0.375, \feedback -> 0.4,
			\spread -> 0, \spreadMode -> 0, \tone -> 0, \size -> 0.5,
			\decay -> 0.5, \freeze -> 0, \dlySend -> 0, \revSend -> 0
		];
		defArgs = IdentityDictionary[
			\send -> 0, \drive -> 0, \crush -> 0, \crushMode -> 0, \comp -> 0, \tilt -> 0,
			\xover -> 650, \noise -> 0, \noiseType -> 1, \noiseDecay -> 0.2,
			\noiseTone -> 1200
		];
		ringArgs = IdentityDictionary[
			\cutoff -> 16000, \reso -> 0, \decay -> 0, \pitch -> 0,
			\slope -> -1, \tone -> 0, \tilt -> 0, \sustain -> 0, \waves -> 0,
			\wavesRate -> 1, \noise -> 0, \noiseRate -> 1, \detune -> 0
		];
		ringFreqs = Array.fill(SculptDefs.ringBands, { |i|
			40 * (2 ** (i * 8.64 / (SculptDefs.ringBands - 1))) });
		ringMute = 1 ! SculptDefs.ringBands;
		posBus = Bus.audio(s, 1);
		postBus = Bus.audio(s, 2);
		tapeBuf = Buffer.alloc(s, (s.sampleRate * (tapeSeconds + tapeTail + 0.1)).asInteger, 2);
		s.sync;
		player = Synth(\sculpt_player, [\out, srcBus, \direct, postBus, \buf, buf, \posBus, posBus], grpSrc);
		monitor = Synth.tail(grpSrc, \sculpt_monitor, [\out, srcBus,
			\inL, context.in_b[0].index, \inR, context.in_b[1].index]);
		// après les effets : c'est là que la bande prend la sortie de la chaîne
		tape = Synth(\sculpt_tape, [\buf, tapeBuf, \bus, srcBus, \posBus, posBus,
			\inL, context.in_b[0].index, \inR, context.in_b[1].index, \tail, tapeTail],
			grpTapOut);
		s.sync;
		tape.run(false);
		monitor.run(false);
		// les effets démarrent en bypass, donc en pause
		mosaic = Synth.newPaused(\sculpt_mosaic, [\bus, srcBus, \bufL, mosBufs[0], \bufR, mosBufs[1],
			\envBase, envBufs[0].bufnum, \envSteps, contourSteps,
			\patBuf, mosPat, \snapBuf, mosSnap, \bypass, 1], grpMos);
		outSynth = Synth(\sculpt_out, [\in, srcBus, \direct, postBus, \out, context.out_b.index], grpOut);

		// La tête d'écriture de MOSAIC (0..1) et le niveau écrit, relayés à
		// Lua tels quels : un poll les lisserait et en perdrait en route.
		mosFunc = OSCFunc({ |msg| lua.sendMsg("/sculpt/mos", msg[3], msg[4], msg[5]) }, '/sculpt/mos');

		posFunc = OSCFunc({ |msg| pos = msg[3] }, '/sculpt/pos');
		this.addPoll(\play_pos, { pos });

		// (pas « load » : engine.load est déjà une fonction de norns)
		this.addCommand(\file, "s", { |msg| this.loadFile(msg[1].asString) });
		// 1 : lecture depuis le début ; 0 : arrêt
		this.addCommand(\play, "i", { |msg|
			playing = msg[1] > 0;
			// pendant un échange de buffer, la lecture repartira à sa fin
			if(swapping.not) {
				if(playing) { player.set(\t_reset, 1, \play, 1) } { player.set(\play, 0) };
			};
		});
		this.addCommand(\level, "f", { |msg| player.set(\level, msg[1]) });

		// La bande.
		// tape_mode : 1 le lecteur lit la bande, 0 le fichier
		this.addCommand(\tape_mode, "i", { |msg|
			onTape = msg[1] > 0;
			// la bande ne tourne que quand on s'en sert
			tape.run(onTape);
			this.swapSource;
		});
		// première prise : 1 démarre (le lecteur se tait), 0 ferme. La
		// longueur revient par /sculpt/tapelen, et la lecture repart.
		this.addCommand(\tape_rec, "i", { |msg|
			if(msg[1] > 0) {
				// Bande vide, le lecteur lit encore le fichier : il continue,
				// et la bande peut prendre le sample traité par la chaîne.
				if(this.readsTape) { player.set(\play, 0) };
				tape.set(\dub, 0, \rec, 1, \t_start, 1);
			} {
				tape.set(\rec, 0);
			};
		});
		// impose la longueur utile, en images (prise calée sur le tempo)
		this.addCommand(\tape_len, "f", { |msg|
			tapeLen = msg[1];
			if(this.readsTape) { player.set(\content, tapeLen.max(1)) };
		});
		this.addCommand(\tape_dub, "i", { |msg| tape.set(\dub, msg[1]) });
		this.addCommand(\tape_sos, "f", { |msg| tape.set(\sos, msg[1]) });
		this.addCommand(\tape_src, "i", { |msg|
			tapeSrc = msg[1];
			tape.set(\src, tapeSrc);
			this.updateBypass;
		});
		this.addCommand(\tape_clear, "i", {
			tape.set(\rec, 0, \dub, 0);
			tapeLen = 0;
			playing = false;
			// bande vide : le lecteur revient au fichier, à l'arrêt
			if(onTape) {
				player.set(\play, 0);
				{ 0.04.wait; player.set(\buf, buf, \content, 0, \t_reset, 1); this.updateBypass }.fork;
			};
			{ 0.05.wait; tapeBuf.zero }.fork;
		});
		this.addCommand(\tape_save, "s", { |msg|
			var path = msg[1].asString;
			if(tapeLen > 64) {
				tapeBuf.write(path, "wav", "int24", tapeLen.asInteger, 0, false, { lua.sendMsg("/sculpt/saved", path) });
			};
		});
		// éteint, le monitor est mis en pause, une fois son fondu fini
		this.addCommand(\monitor, "f", { |msg|
			monOn = msg[1] > 0;
			if(monOn) { monitor.run(true) };
			monitor.set(\level, msg[1]);
			// rallumé entre-temps, il reste en marche
			if(monOn.not) { { 0.3.wait; if(monOn.not) { monitor.run(false) } }.fork };
		});
		tapeFuncs = [
			// La prise est finie : sa longueur est celle de la bande, et la
			// lecture repart du début (Lua peut ensuite l'arrondir).
			OSCFunc({ |msg|
				var fromFile = playing and: { this.readsTape.not };
				var go = {
					player.set(\buf, tapeBuf, \content, tapeLen.max(1), \t_reset, 1, \play, 1);
					this.updateBypass;
				};
				tapeLen = msg[3];
				playing = true;
				// Le lecteur passe du fichier à la bande. S'il jouait, on coupe
				// d'abord le fichier (fondu de 10 ms) : la boucle part 12 ms
				// plus tard, et garde ensuite ce décalage sans dériver.
				if(onTape) {
					if(fromFile) { player.set(\play, 0); { 0.012.wait; go.value }.fork } { go.value };
				};
				lua.sendMsg("/sculpt/tapelen", tapeLen, context.server.sampleRate);
			}, '/sculpt/tapelen'),
			OSCFunc({ |msg| lua.sendMsg("/sculpt/taperec", msg[3], msg[4], msg[5]) }, '/sculpt/taperec')
		];

		// Suiveurs de niveau. fol_set : emplacement (0..3), marche, entrée
		// (0 après la source, 1 après la chaîne, 2 entrée du norns).
		folFunc = OSCFunc({ |msg| lua.sendMsg("/sculpt/fol", msg[3], msg[4]) }, '/sculpt/fol');
		this.addCommand(\fol_set, "iii", { |msg|
			var slot = msg[1].clip(0, 3), on = msg[2] > 0, input = msg[3];
			followers[slot] !? { |f| f.free };
			followers[slot] = nil;
			if(on) {
				followers[slot] = Synth(\sculpt_follow, [\bus, srcBus,
					\inL, context.in_b[0].index, \inR, context.in_b[1].index,
					\ext, (input == 2).asInteger, \slot, slot] ++ folArgs[slot].getPairs,
					if(input == 1) { grpTapOut } { grpTapSrc });
			};
		});
		[\gain, \tone, \rise, \fall].do { |key|
			this.addCommand(("fol_" ++ key).asSymbol, "if", { |msg|
				var slot = msg[1].clip(0, 3);
				folArgs[slot][key] = msg[2];
				followers[slot] !? { |f| f.set(key, msg[2]) };
			});
		};
		// le reste du lecteur : une commande par argument du synth
		[\rate, \dir, \start, \len, \xfade, \glide].do { |key|
			this.addCommand(("src_" ++ key).asSymbol, "f", { |msg| player.set(key, msg[1]) });
		};

		// MOSAIC : une commande par réglage, du même nom que l'argument du synth
		[\pitch, \rate, \size, \contour, \scan, \spray, \feedback, \wet, \send, \pattern,
			\randPitch, \randRate, \randSize, \randAmp, \randRev].do { |key|
			this.addCommand(("mos_" ++ key).asSymbol, "f", { |msg| mosaic.set(key, msg[1]) });
		};
		// 0 : retard, 1 : position fixe, 2 : stretch
		this.addCommand(\mos_scan_mode, "i", { |msg| mosaic.set(\scanMode, msg[1]) });
		// 0 : tirage par grain, 1 : ondulation
		this.addCommand(\mos_spray_mode, "i", { |msg| mosaic.set(\sprayMode, msg[1]) });
		// 0 : désaccord, 1 : notes de la gamme, 2 : libre
		this.addCommand(\mos_rand_pitch_mode, "i", { |msg| mosaic.set(\randPitchMode, msg[1]) });
		// les 8 notes du motif, en demi-tons
		this.addCommand(\mos_pat, "ffffffff", { |msg| mosPat.setn(0, msg[1..8]) });
		// la gamme : pour chaque demi-ton de l'octave, la note juste en dessous
		this.addCommand(\mos_snap, "ffffffffffff", { |msg| mosSnap.setn(0, msg[1..12]) });
		// recale la cadence et le motif sur l'instant
		this.addCommand(\mos_sync, "i", { |msg| mosaic.set(\t_sync, 1) });
		this.addCommand(\mos_lock, "i", { |msg| mosLocked = msg[1] > 0; mosaic.set(\lock, msg[1]) });
		this.addCommand(\mos_bypass, "i", { |msg| this.setBypass(msg[1] > 0) });

		// RING : les réglages sont gardés ici, puisque le synth n'existe pas
		// tant que l'effet est éteint
		[\cutoff, \reso, \decay, \pitch, \slope, \tone, \tilt, \sustain, \waves,
			\wavesRate, \noise, \noiseRate, \detune].do { |key|
			this.addCommand(("ring_" ++ key).asSymbol, "f", { |msg|
				ringArgs[key] = msg[1];
				ringShape !? { ringShape.set(key, msg[1]) };
			});
		};
		// la place des 48 bandes et leur poids, d'après la gamme
		this.addCommand(\ring_freqs, String.fill(SculptDefs.ringBands, $f), { |msg|
			ringFreqs = msg[1..SculptDefs.ringBands];
			ringShape !? { ringShape.setn(\freqs, ringFreqs) };
		});
		this.addCommand(\ring_mute, String.fill(SculptDefs.ringBands, $f), { |msg|
			ringMute = msg[1..SculptDefs.ringBands];
			ringShape !? { ringShape.setn(\mute, ringMute) };
		});
		this.addCommand(\ring_wet, "f", { |msg|
			ringWet = msg[1];
			ringSynth !? { ringSynth.set(\wet, msg[1]) };
		});
		this.addCommand(\ring_send, "f", { |msg|
			ringSend = msg[1];
			ringSynth !? { ringSynth.set(\send, msg[1]) };
		});
		this.addCommand(\ring_bypass, "i", { |msg| this.setRing(msg[1] == 0) });

		// DEFORM : mêmes règles que RING
		[\send, \drive, \crush, \crushMode, \comp, \tilt, \xover,
			\noise, \noiseType, \noiseDecay, \noiseTone].do { |key|
			this.addCommand(("def_" ++ key).asSymbol, "f", { |msg|
				defArgs[key] = msg[1];
				defSynth !? { defSynth.set(key, msg[1]) };
			});
		};
		this.addCommand(\def_wet, "f", { |msg|
			defWet = msg[1];
			defSynth !? { defSynth.set(\wet, msg[1]) };
		});
		this.addCommand(\def_bypass, "i", { |msg| this.setDeform(msg[1] == 0) });

		// VAST : mêmes règles, plus deux actions
		[\dlyMix, \revMix, \dlySend, \revSend, \time, \feedback, \spread, \spreadMode,
			\tone, \size, \decay, \freeze].do { |key|
			this.addCommand(("vast_" ++ key).asSymbol, "f", { |msg|
				vastArgs[key] = msg[1];
				vastSynth !? { vastSynth.set(key, msg[1]) };
			});
		};
		this.addCommand(\vast_clear, "i", { vastSynth !? { vastSynth.set(\t_clear, 1) } });
		this.addCommand(\vast_bypass, "i", { |msg| this.setVast(msg[1] == 0) });
	}

	// Bypass de MOSAIC : le synth fait un fondu vers le signal direct, puis il
	// est mis en pause. Au retour, il reprend avant de rouvrir l'effet.
	// Le buffer est effacé à la mise en pause : sans ça, il garde ce qu'il
	// contenait et le rallumage ressort un bout du son d'avant. On préfère
	// un début silencieux, le temps que la tête d'écriture remplisse.
	// Sauf si le buffer est verrouillé : il est alors gardé exprès, et
	// l'effacer laisserait un buffer vide que rien ne vient remplir.
	setBypass { |on|
		mosBypassed = on;
		if(on) {
			mosaic.set(\bypass, 1);
			{ 0.1.wait; if(mosBypassed) {
				mosaic.run(false);
				if(mosLocked.not) { mosBufs.do(_.zero) };
			} }.fork;
		} {
			mosaic.run(true);
			mosaic.set(\bypass, 0);
		};
	}

	// RING s'allume et s'éteint en se défaisant : un filtre résonnant garde
	// de l'énergie, et un synth seulement mis en pause la relâcherait au
	// rallumage. Éteint, il ne coûte donc rien non plus.
	setRing { |on|
		if(on) {
			if(ringSynth.isNil) {
				ringShape = Synth(\sculpt_ring_shape,
					[\out, ringCtl.index, \freqs, ringFreqs, \mute, ringMute]
						++ ringArgs.getPairs, grpRing);
				ringSynth = Synth(\sculpt_ring,
					[\bus, srcBus, \ctl, ringCtl.index, \wet, ringWet, \send, ringSend,
						\bypass, 1],
					ringShape, \addAfter);
				ringSynth.set(\bypass, 0);
			};
		} {
			if(ringSynth.notNil) {
				var syn = ringSynth, shp = ringShape;
				ringSynth = nil; ringShape = nil;
				syn.set(\bypass, 1);
				{ 0.12.wait; syn.free; shp.free; }.fork;
			};
		};
	}

	// DEFORM s'allume et s'éteint comme RING, en se faisant et se défaisant.
	setDeform { |on|
		if(on) {
			if(defSynth.isNil) {
				defSynth = Synth(\sculpt_deform,
					[\bus, srcBus, \wet, defWet, \bypass, 1] ++ defArgs.getPairs, grpDef);
				defSynth.set(\bypass, 0);
			};
		} {
			if(defSynth.notNil) {
				var syn = defSynth;
				defSynth = nil;
				syn.set(\bypass, 1);
				{ 0.12.wait; syn.free; }.fork;
			};
		};
	}

	// VAST s'allume et s'éteint comme les autres effets : en se faisant et
	// se défaisant, pour ne rien garder de ses queues d'une fois sur l'autre.
	setVast { |on|
		if(on) {
			if(vastSynth.isNil) {
				vastSynth = Synth(\sculpt_vast,
					[\bus, srcBus, \bypass, 1] ++ vastArgs.getPairs, grpVast);
				vastSynth.set(\bypass, 0);
			};
		} {
			if(vastSynth.notNil) {
				var syn = vastSynth;
				vastSynth = nil;
				syn.set(\bypass, 1);
				{ 0.12.wait; syn.free; }.fork;
			};
		};
	}

	// Enveloppe d'un grain pour CONTOUR = k. Au centre (0) : une cloche
	// douce. Vers -1 : attaque franche puis descente (percussif). Vers +1 :
	// montée puis fin franche (effet « à l'envers »).
	contourEnv { |k, n|
		^Array.fill(n, { |j|
			var x = j / (n - 1);
			var bell = (x * pi).sin.squared;
			var ramp = if(k < 0) {
				if(x < 0.02) { x / 0.02 } { 1 - ((x - 0.02) / 0.98) };
			} {
				if(x > 0.98) { (1 - x) / 0.02 } { x / 0.98 };
			};
			(bell * (1 - k.abs)) + (ramp * k.abs);
		});
	}

	// Forme d'onde approximative : pour chaque colonne, la crête d'un court
	// extrait pris à cet endroit du fichier. Lire tout un fichier de 5 min
	// dans sclang serait trop long.
	wavePeaks { |sf, frames|
		var chunk = 512;
		^waveCols.collect { |i|
			// readData raccourcit le tableau en fin de fichier : un neuf par colonne
			var data = Signal.newClear(chunk * sf.numChannels);
			sf.seek((i * frames / waveCols).asInteger, 0);
			sf.readData(data);
			if(data.size > 0) { data.peak } { 0 };
		};
	}

	// Charge un fichier en RAM, puis le donne au lecteur. Répond à Lua par
	// /sculpt/loaded : durée en secondes (0 = échec), puis la forme d'onde.
	// Le lecteur lit la bande quand on l'a choisie et qu'elle contient quelque
	// chose. Vide, elle laisse le lecteur sur le fichier.
	readsTape { ^onTape and: { tapeLen > 64 } }

	// Une bande enregistrée à la sortie de la chaîne porte déjà les effets :
	// tant que l'entrée reste sur la sortie de la chaîne, sa lecture la
	// contourne. Sinon chaque passage, et chaque overdub, les appliquerait
	// une fois de plus. Le fichier, lui, traverse toujours la chaîne.
	updateBypass {
		player.set(\bp, (this.readsTape and: { tapeSrc == 1 }).asInteger);
	}

	// Le lecteur change de buffer : le fichier ou la bande. Comme pour un
	// chargement, on coupe le son le temps de l'échange.
	swapSource {
		var b = if(this.readsTape) { tapeBuf } { buf };
		var content = if(this.readsTape) { tapeLen.max(1) } { 0 };
		swapping = true;
		player.set(\play, 0);
		{
			0.04.wait;
			player.set(\buf, b, \content, content, \t_reset, 1);
			this.updateBypass;
			swapping = false;
			if(playing) { player.set(\play, 1) };
		}.fork;
	}

	loadFile { |path|
		var s = context.server;
		var sf = SoundFile.openRead(path);
		var id, frames, peaks, channels, seconds;
		loadId = loadId + 1;
		id = loadId;
		if(sf.isNil) {
			("sculpt: cannot read " ++ path).postln;
			lua.sendMsg("/sculpt/loaded", 0);
			^this;
		};
		frames = min(sf.numFrames, (sf.sampleRate * maxSeconds).asInteger);
		seconds = frames / sf.sampleRate;
		peaks = this.wavePeaks(sf, frames);
		// mono : le même canal des deux côtés ; au-delà de 2 canaux : les 2 premiers
		channels = if(sf.numChannels > 1) { [0, 1] } { [0, 0] };
		sf.close;
		Buffer.readChannel(s, path, 0, frames, channels, action: { |b|
			if(id == loadId) {
				var old = buf;
				// Changer de buffer en pleine lecture ferait un clic : on coupe
				// d'abord le son (fondu de 10 ms dans le synth), on échange,
				// puis la lecture repart du début du nouveau sample.
				// (buf change tout de suite côté sclang : si un autre chargement
				// arrive pendant le fondu, chacun libère bien son ancien buffer)
				buf = b;
				// un fichier chargé pendant qu'on lit la bande attend son tour
				if(this.readsTape.not) {
					swapping = true;
					player.set(\play, 0);
				};
				{
					0.04.wait;
					if(this.readsTape.not) {
						player.set(\buf, b, \content, 0, \t_reset, 1);
						swapping = false;
						if(playing) { player.set(\play, 1) };
					};
					lua.sendMsg("/sculpt/loaded", seconds, *peaks);
					0.2.wait;
					old.free;
				}.fork;
			} {
				b.free;
			};
		});
	}

	free {
		posFunc.free;
		mosFunc.free;
		folFunc.free;
		tapeFuncs.do(_.free);
		[tape, monitor].do { |x| x !? { x.free } };
		tapeBuf.free; posBus.free; postBus.free;
		followers.do { |f| f !? { f.free } };
		[grpTapSrc, grpTapOut].do { |g| g !? { g.free } };
		[player, mosaic, ringShape, ringSynth, defSynth, vastSynth, outSynth,
			grpSrc, grpMos, grpRing, grpDef, grpVast, grpFx, grpOut].do { |x| x !? { x.free } };
		ringCtl.free;
		[srcBus, buf].do(_.free);
		mosBufs.do(_.free);
		[mosPat, mosSnap].do(_.free);
		envBufs.do(_.free);
	}
}
