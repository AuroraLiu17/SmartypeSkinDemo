import com.smartype.skinlab.domain.model.*;
import com.smartype.skinlab.domain.usecase.*;
import java.nio.file.*;
import java.util.*;

/** Reopen the four browser exports with the same Kotlin codec as the APK. */
class CheckStardust {
  public static void main(String[] args) throws Exception {
    List<KeySlot> keys = SkinCodecKt.readTemplate(Files.newInputStream(Path.of("creator/smartype-skin/assets/layout.json")));
    SkinCodec codec = new SkinCodec(keys, image -> { throw new AssertionError("Unexpected embedded image"); });
    Skin source = codec.decode(Files.readAllBytes(Path.of("examples/Stardust.skin.json")));
    Set<String> seen = new HashSet<>();
    for(String path: args) {
      byte[] data=Files.readAllBytes(Path.of(path));
      Skin skin=codec.decode(data);
      Backlight light=skin.getBacklight();
      if (!skin.getCompatible() || !skin.getThreeD() || !skin.getKeys().equals(source.getKeys()) ||
          !skin.getStyle().equals(source.getStyle()) || !seen.add(skin.getId()))
          throw new AssertionError(path);
      Skin again=codec.decode(SkinExportKt.exportData(data,skin,keys,light));
      if(!again.getBacklight().equals(light) || !again.getKeys().equals(skin.getKeys())) throw new AssertionError("Export mismatch");
      System.out.println("PASS "+skin.getId()+" / "+skin.getName()+" / "+light);
    }
    if (seen.size()!=4) throw new AssertionError("Expected 4 downloads");
  }
}
