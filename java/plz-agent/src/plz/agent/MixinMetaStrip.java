package plz.agent;

import java.nio.charset.StandardCharsets;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.TypePath;

final class MixinMetaStrip {
    private static final String[] PREFIXES = { "Lorg/spongepowered/asm/mixin/", "Lcom/llamalad7/mixinextras/" };
    private static final byte[][] MARKERS = {
        PREFIXES[0].getBytes(StandardCharsets.UTF_8), PREFIXES[1].getBytes(StandardCharsets.UTF_8)
    };

    private MixinMetaStrip() {
    }

    // ByteBuddy (ZombieBuddy) refuses to rebuild a class carrying @MixinMerged, whose @Target is empty.
    static byte[] apply(byte[] bytes) {
        if (!LuaPublicPass.contains(bytes, MARKERS[0]) && !LuaPublicPass.contains(bytes, MARKERS[1])) {
            return bytes;
        }
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                return ours(desc) ? null : super.visitAnnotation(desc, visible);
            }

            @Override
            public AnnotationVisitor visitTypeAnnotation(int ref, TypePath path, String desc, boolean visible) {
                return ours(desc) ? null : super.visitTypeAnnotation(ref, path, desc, visible);
            }

            @Override
            public FieldVisitor visitField(int access, String name, String desc, String signature, Object value) {
                return new FieldVisitor(Opcodes.ASM9, super.visitField(access, name, desc, signature, value)) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                        return ours(d) ? null : super.visitAnnotation(d, visible);
                    }

                    @Override
                    public AnnotationVisitor visitTypeAnnotation(int ref, TypePath path, String d, boolean visible) {
                        return ours(d) ? null : super.visitTypeAnnotation(ref, path, d, visible);
                    }
                };
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, desc, signature, exceptions)) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                        return ours(d) ? null : super.visitAnnotation(d, visible);
                    }

                    @Override
                    public AnnotationVisitor visitParameterAnnotation(int parameter, String d, boolean visible) {
                        return ours(d) ? null : super.visitParameterAnnotation(parameter, d, visible);
                    }

                    @Override
                    public AnnotationVisitor visitTypeAnnotation(int ref, TypePath path, String d, boolean visible) {
                        return ours(d) ? null : super.visitTypeAnnotation(ref, path, d, visible);
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }

    private static boolean ours(String desc) {
        return desc.startsWith(PREFIXES[0]) || desc.startsWith(PREFIXES[1]);
    }
}
