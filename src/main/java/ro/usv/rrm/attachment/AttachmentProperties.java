package ro.usv.rrm.attachment;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Setările pentru atașamente (TO-37).
 *
 * @param directory directorul în care se salvează fișierele PDF
 * @param maxSize dimensiunea maximă a unui fișier
 */
@ConfigurationProperties("rrm.attachments")
public record AttachmentProperties(Path directory, DataSize maxSize) {}
