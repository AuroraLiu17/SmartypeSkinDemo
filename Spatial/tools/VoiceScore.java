import com.smartype.skinlab.domain.model.*;
import com.smartype.skinlab.domain.usecase.*;
import java.nio.file.*;
import java.util.*;

/** Use the exact compiled Android codec and voicing rules. No independent Java sound mapping. */
class VoiceScore {
    // The short demo should expose all four strikes, including when heard out of context.
    private static TypewriterMechanism audition() {
        for(int seed=0;seed<100;seed++) {
            var trial=new TypewriterMechanism(kotlin.random.RandomKt.Random(seed));
            var parts=new HashSet<String>();
            String previous=null;
            for(int i=0;i<8;i++) {
                String sample=trial.event("KeyA",true,i*220L).get(0).getSample();
                if(sample.equals(previous))throw new AssertionError("Repeated writer sample");
                parts.add(sample);
                previous=sample;
            }
            if(parts.size()==4)return new TypewriterMechanism(kotlin.random.RandomKt.Random(seed));
        }
        throw new AssertionError("Missing writer sample");
    }
    public static void main(String[] args) throws Exception {
        var keys=SkinCodecKt.readTemplate(Files.newInputStream(Path.of("creator/smartype-skin/assets/layout.json")));
        var index=new HashMap<String, KeySlot>();
        for (var k : keys) index.put(k.getCode(),k);
        var codec=new SkinCodec(keys, image -> { throw new AssertionError("Unexpected embedded image"); });
        var source=codec.decode(Files.readAllBytes(Path.of("examples/Stardust.skin.json")));
        var seen=EnumSet.noneOf(KeySound.class);
        for(String filename:args) {
            var data=Files.readAllBytes(Path.of(filename));
            var skin=codec.decode(data);
            var voice=skin.getKeySound();
            if(!seen.add(voice) || !skin.getCompatible() ||
                !skin.getId().equals("listen."+voice.getToken()) || skin.getSoundOverride()!=voice ||
                !skin.getKeys().equals(source.getKeys()) || !skin.getBacklight().equals(source.getBacklight()))
                throw new AssertionError(filename);
            var saved=codec.decode(SkinExportKt.exportData(data,skin,keys,skin.getBacklight()));
            if(saved.getSoundOverride()!=voice || saved.getKeySound()!=voice)
                throw new AssertionError("Changed on export "+filename);
            // Fix only the audition's random seed. Use the same playing rules as the live app.
            var writer=voice==KeySound.TYPEWRITER?audition():null;
            int[] starts={140,437,680,905,1065,1265,1480,1665,1955,2390};
            int slot=0;
            for (var code : List.of("KeyS","KeyM","KeyA","KeyR","KeyT","KeyY","KeyP","KeyE","Space","Enter")) {
                int start=starts[slot++];
                for (boolean down:List.of(true,false)) {
                    int time=start+(down?0:(code.equals("Enter") || code.equals("Space"))?155:106);
                    var notes=voice==KeySound.TYPEWRITER ? writer.event(code,down,time)
                        : List.of(KeyCue.Companion.forKey(voice,index.get(code),down));
                    for(var cue:notes) {
                        System.out.println(String.join(" ",voice.getToken(),voice.getTitle(),code,down?"1":"0",
                            cue.getSample(),Float.toString(cue.getLeft()),Float.toString(cue.getRight()),
                            Float.toString(cue.getRate()),Long.toString(time+cue.getDelayMs()),Long.toString(cue.getTaperAfterMs())));
                    }
                }
            }
        }
        if(seen.size()!=KeySound.values().length)throw new AssertionError("Missing sound");
    }
}
