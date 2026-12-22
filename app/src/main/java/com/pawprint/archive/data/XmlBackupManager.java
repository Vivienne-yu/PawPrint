package com.pawprint.archive.data;

import android.content.Context;
import android.text.TextUtils;
import android.util.Xml;

import com.pawprint.archive.data.model.Pet;
import com.pawprint.archive.data.model.PetRecord;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlSerializer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * XML 序列化与解析备份工具（对应教材 6.3 XmlSerializer + XmlPullParser）。
 *
 * 输出路径：应用私有目录 files/backup/export.xml。
 */
public final class XmlBackupManager {

    private static final String DIR_BACKUP = "backup";
    private static final String FILE_EXPORT_XML = "export.xml";

    public static final class ParsedBackup {
        public final List<Pet> pets = new ArrayList<>();
        public final List<PetRecord> records = new ArrayList<>();
    }

    private XmlBackupManager() {
    }

    public static File getExportFile(Context context) {
        File dir = new File(context.getFilesDir(), DIR_BACKUP);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return new File(dir, FILE_EXPORT_XML);
    }

    /** 使用 XmlSerializer 将当前账号宠物与记录写入 XML 文件（对应教材 6.3.1）。 */
    public static File exportXml(Context context,
                                 long ownerId,
                                 List<Pet> pets,
                                 List<PetRecord> records) throws IOException {
        File outFile = getExportFile(context);
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            XmlSerializer ser = Xml.newSerializer();
            ser.setOutput(fos, StandardCharsets.UTF_8.name());
            ser.startDocument(StandardCharsets.UTF_8.name(), true);
            ser.setFeature("http://xmlpull.org/v1/doc/features.html#indent-output", true);

            ser.startTag(null, "pawprint");
            ser.attribute(null, "ownerId", String.valueOf(ownerId));
            ser.attribute(null, "exportedAt", String.valueOf(System.currentTimeMillis()));

            ser.startTag(null, "pets");
            if (pets != null) {
                for (Pet pet : pets) {
                    ser.startTag(null, "pet");
                    ser.attribute(null, "id", String.valueOf(pet.id));
                    writeTag(ser, "name", pet.name);
                    writeTag(ser, "species", pet.species);
                    writeTag(ser, "breed", pet.breed);
                    writeTag(ser, "gender", String.valueOf(pet.gender));
                    writeTag(ser, "birthday", pet.birthday);
                    writeTag(ser, "weightKg", pet.weightKg == null ? "" : String.valueOf(pet.weightKg));
                    writeTag(ser, "avatarPath", pet.avatarPath);
                    ser.endTag(null, "pet");
                }
            }
            ser.endTag(null, "pets");

            ser.startTag(null, "records");
            if (records != null) {
                for (PetRecord r : records) {
                    ser.startTag(null, "record");
                    ser.attribute(null, "petId", String.valueOf(r.petId));
                    writeTag(ser, "type", String.valueOf(r.type));
                    writeTag(ser, "title", r.title);
                    writeTag(ser, "note", r.note);
                    writeTag(ser, "value", r.value == null ? "" : String.valueOf(r.value));
                    writeTag(ser, "happenAt", String.valueOf(r.happenAt));
                    ser.endTag(null, "record");
                }
            }
            ser.endTag(null, "records");

            ser.endTag(null, "pawprint");
            ser.endDocument();
            ser.flush();
        }
        return outFile;
    }

    /** 使用 XmlPullParser 解析本地 XML 备份文件（对应教材 6.3.3）。 */
    public static ParsedBackup parseXml(Context context) throws IOException, XmlPullParserException {
        File file = getExportFile(context);
        if (!file.exists()) {
            return null;
        }
        ParsedBackup result = new ParsedBackup();
        try (FileInputStream fis = new FileInputStream(file)) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(fis, StandardCharsets.UTF_8.name());

            Pet currentPet = null;
            PetRecord currentRecord = null;
            int eventType = parser.getEventType();

            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    if ("pet".equals(tag)) {
                        currentPet = new Pet();
                        currentPet.id = parseLongSafe(parser.getAttributeValue(null, "id"), 0L);
                    } else if ("record".equals(tag)) {
                        currentRecord = new PetRecord();
                        currentRecord.petId = parseLongSafe(parser.getAttributeValue(null, "petId"), 0L);
                    } else if (currentPet != null) {
                        String val = parser.nextText();
                        switch (tag) {
                            case "name":
                                currentPet.name = val;
                                break;
                            case "species":
                                currentPet.species = val;
                                break;
                            case "breed":
                                currentPet.breed = val;
                                break;
                            case "gender":
                                currentPet.gender = (int) parseLongSafe(val, 0L);
                                break;
                            case "birthday":
                                currentPet.birthday = val;
                                break;
                            case "weightKg":
                                currentPet.weightKg = parseDoubleNullable(val);
                                break;
                            case "avatarPath":
                                currentPet.avatarPath = val;
                                break;
                            default:
                                break;
                        }
                    } else if (currentRecord != null) {
                        String val = parser.nextText();
                        switch (tag) {
                            case "type":
                                currentRecord.type = (int) parseLongSafe(val, PetRecord.TYPE_NOTE);
                                break;
                            case "title":
                                currentRecord.title = val;
                                break;
                            case "note":
                                currentRecord.note = val;
                                break;
                            case "value":
                                currentRecord.value = parseDoubleNullable(val);
                                break;
                            case "happenAt":
                                currentRecord.happenAt = parseLongSafe(val, System.currentTimeMillis());
                                break;
                            default:
                                break;
                        }
                    }
                } else if (eventType == XmlPullParser.END_TAG) {
                    String tag = parser.getName();
                    if ("pet".equals(tag) && currentPet != null) {
                        result.pets.add(currentPet);
                        currentPet = null;
                    } else if ("record".equals(tag) && currentRecord != null) {
                        result.records.add(currentRecord);
                        currentRecord = null;
                    }
                }
                eventType = parser.next();
            }
        }
        return result;
    }

    private static void writeTag(XmlSerializer ser, String tag, String value) throws IOException {
        ser.startTag(null, tag);
        ser.text(value == null ? "" : value);
        ser.endTag(null, tag);
    }

    private static long parseLongSafe(String s, long fallback) {
        if (TextUtils.isEmpty(s)) {
            return fallback;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static Double parseDoubleNullable(String s) {
        if (TextUtils.isEmpty(s)) {
            return null;
        }
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
