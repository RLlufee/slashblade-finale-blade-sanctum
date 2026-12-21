package qwq.qingyi.annihilationblade.render_engine.gl;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL20;

/**
 * 26.1.2 自研 OpenGL Uniform 封装（100% 兼容 1.21.1 {@code com.mojang.blaze3d.shaders.Uniform} 调用面）。
 * <p>
 * 支持脏标记惰性上传、全部 {@code float(1..4)} / {@code int(1..4)} / {@code mat3} / {@code mat4} 重载，
 * 并提供空安全占位实例 {@link #DUMMY} 供 {@link EngineShaderProgram#safeGetUniform(String)} 返回。
 */
public final class EngineUniform {
    public static final int TYPE_INT1 = 0;
    public static final int TYPE_INT2 = 1;
    public static final int TYPE_INT3 = 2;
    public static final int TYPE_INT4 = 3;
    public static final int TYPE_FLOAT1 = 4;
    public static final int TYPE_FLOAT2 = 5;
    public static final int TYPE_FLOAT3 = 6;
    public static final int TYPE_FLOAT4 = 7;
    public static final int TYPE_MAT2 = 8;
    public static final int TYPE_MAT3 = 9;
    public static final int TYPE_MAT4 = 10;

    /** 被驱动裁剪或未声明 Uniform 时返回的只读空安全占位对象，所有 set 调用均为零开销空操作。 */
    public static final EngineUniform DUMMY = new EngineUniform();

    /** 仅渲染线程使用的共享 16-float / 4-int 上传暂存缓冲，避免每帧分配堆外内存。 */
    private static final FloatBuffer SCRATCH_FLOATS = BufferUtils.createFloatBuffer(16);
    private static final IntBuffer SCRATCH_INTS = BufferUtils.createIntBuffer(4);

    private final boolean dummy;
    private final String name;
    private final int type;
    private final int count;
    private final float[] floatValues;
    private final int[] intValues;
    private int location = -1;
    private boolean dirty;

    private EngineUniform() {
        this.dummy = true;
        this.name = "<dummy>";
        this.type = TYPE_FLOAT4;
        this.count = 4;
        this.floatValues = new float[4];
        this.intValues = null;
        this.location = -1;
        this.dirty = false;
    }

    public EngineUniform(String name, int type, int count) {
        this.dummy = false;
        this.name = name;
        this.type = type;
        this.count = Math.max(1, count);
        if (type <= TYPE_INT4) {
            this.intValues = new int[Math.max(4, this.count)];
            this.floatValues = null;
        } else {
            this.floatValues = new float[Math.max(16, this.count)];
            this.intValues = null;
            if (type == TYPE_MAT4) {
                this.floatValues[0] = 1.0F;
                this.floatValues[5] = 1.0F;
                this.floatValues[10] = 1.0F;
                this.floatValues[15] = 1.0F;
            } else if (type == TYPE_MAT3) {
                this.floatValues[0] = 1.0F;
                this.floatValues[4] = 1.0F;
                this.floatValues[8] = 1.0F;
            } else if (type == TYPE_MAT2) {
                this.floatValues[0] = 1.0F;
                this.floatValues[3] = 1.0F;
            }
        }
        this.dirty = true;
    }

    public static int parseType(String jsonType, int count) {
        if ("int".equalsIgnoreCase(jsonType)) {
            return switch (count) {
                case 2 -> TYPE_INT2;
                case 3 -> TYPE_INT3;
                case 4 -> TYPE_INT4;
                default -> TYPE_INT1;
            };
        }
        if ("matrix4x4".equalsIgnoreCase(jsonType)) {
            return TYPE_MAT4;
        }
        if ("matrix3x3".equalsIgnoreCase(jsonType)) {
            return TYPE_MAT3;
        }
        if ("matrix2x2".equalsIgnoreCase(jsonType)) {
            return TYPE_MAT2;
        }
        return switch (count) {
            case 2 -> TYPE_FLOAT2;
            case 3 -> TYPE_FLOAT3;
            case 4 -> TYPE_FLOAT4;
            case 9 -> TYPE_MAT3;
            case 16 -> TYPE_MAT4;
            default -> TYPE_FLOAT1;
        };
    }

    public String getName() {
        return this.name;
    }

    public int getLocation() {
        return this.location;
    }

    public boolean isDummy() {
        return this.dummy;
    }

    void setLocation(int loc) {
        this.location = loc;
        if (loc >= 0) {
            this.dirty = true;
        }
    }

    void markDirty() {
        if (!this.dummy) {
            this.dirty = true;
        }
    }

    public void set(float x) {
        if (this.dummy) return;
        if (this.floatValues != null) {
            this.floatValues[0] = x;
        } else if (this.intValues != null) {
            this.intValues[0] = (int) x;
        }
        this.dirty = true;
    }

    public void set(float x, float y) {
        if (this.dummy) return;
        if (this.floatValues != null) {
            this.floatValues[0] = x;
            this.floatValues[1] = y;
        } else if (this.intValues != null) {
            this.intValues[0] = (int) x;
            this.intValues[1] = (int) y;
        }
        this.dirty = true;
    }

    public void set(float x, float y, float z) {
        if (this.dummy) return;
        if (this.floatValues != null) {
            this.floatValues[0] = x;
            this.floatValues[1] = y;
            this.floatValues[2] = z;
        } else if (this.intValues != null) {
            this.intValues[0] = (int) x;
            this.intValues[1] = (int) y;
            this.intValues[2] = (int) z;
        }
        this.dirty = true;
    }

    public void set(float x, float y, float z, float w) {
        if (this.dummy) return;
        if (this.floatValues != null) {
            this.floatValues[0] = x;
            this.floatValues[1] = y;
            this.floatValues[2] = z;
            this.floatValues[3] = w;
        } else if (this.intValues != null) {
            this.intValues[0] = (int) x;
            this.intValues[1] = (int) y;
            this.intValues[2] = (int) z;
            this.intValues[3] = (int) w;
        }
        this.dirty = true;
    }

    public void set(int x) {
        if (this.dummy) return;
        if (this.intValues != null) {
            this.intValues[0] = x;
        } else if (this.floatValues != null) {
            this.floatValues[0] = x;
        }
        this.dirty = true;
    }

    public void set(int x, int y) {
        if (this.dummy) return;
        if (this.intValues != null) {
            this.intValues[0] = x;
            this.intValues[1] = y;
        } else if (this.floatValues != null) {
            this.floatValues[0] = x;
            this.floatValues[1] = y;
        }
        this.dirty = true;
    }

    public void set(int x, int y, int z) {
        if (this.dummy) return;
        if (this.intValues != null) {
            this.intValues[0] = x;
            this.intValues[1] = y;
            this.intValues[2] = z;
        } else if (this.floatValues != null) {
            this.floatValues[0] = x;
            this.floatValues[1] = y;
            this.floatValues[2] = z;
        }
        this.dirty = true;
    }

    public void set(int x, int y, int z, int w) {
        if (this.dummy) return;
        if (this.intValues != null) {
            this.intValues[0] = x;
            this.intValues[1] = y;
            this.intValues[2] = z;
            this.intValues[3] = w;
        } else if (this.floatValues != null) {
            this.floatValues[0] = x;
            this.floatValues[1] = y;
            this.floatValues[2] = z;
            this.floatValues[3] = w;
        }
        this.dirty = true;
    }

    public void setSafe(float x, float y, float z, float w) {
        if (this.dummy) return;
        if (this.type >= TYPE_FLOAT1) {
            this.set(x, y, z, w);
        }
    }

    public void setSafe(int x, int y, int z, int w) {
        if (this.dummy) return;
        if (this.type <= TYPE_INT4) {
            this.set(x, y, z, w);
        }
    }

    public void set(float[] values) {
        if (this.dummy || values == null || values.length == 0) return;
        if (this.floatValues != null) {
            int n = Math.min(values.length, this.floatValues.length);
            System.arraycopy(values, 0, this.floatValues, 0, n);
        } else if (this.intValues != null) {
            int n = Math.min(values.length, this.intValues.length);
            for (int i = 0; i < n; i++) {
                this.intValues[i] = (int) values[i];
            }
        }
        this.dirty = true;
    }

    public void set(Vector3f v) {
        if (v != null) this.set(v.x, v.y, v.z);
    }

    public void set(Vector3fc v) {
        if (v != null) this.set(v.x(), v.y(), v.z());
    }

    public void set(Vector4f v) {
        if (v != null) this.set(v.x, v.y, v.z, v.w);
    }

    public void set(Vector4fc v) {
        if (v != null) this.set(v.x(), v.y(), v.z(), v.w());
    }

    public void set(Matrix3f m) {
        if (this.dummy || m == null || this.floatValues == null) return;
        m.get(this.floatValues);
        this.dirty = true;
    }

    public void set(Matrix3fc m) {
        if (this.dummy || m == null || this.floatValues == null) return;
        m.get(this.floatValues);
        this.dirty = true;
    }

    public void set(Matrix4f m) {
        if (this.dummy || m == null || this.floatValues == null) return;
        m.get(this.floatValues);
        this.dirty = true;
    }

    public void set(Matrix4fc m) {
        if (this.dummy || m == null || this.floatValues == null) return;
        m.get(this.floatValues);
        this.dirty = true;
    }

    /** 将当前脏值立即提交至已绑定的 OpenGL 着色器程序（兼容 1.21.1 {@code Uniform#upload()}）。 */
    public void upload() {
        this.uploadIfDirty();
    }

    /** 将脏值提交给当前绑定的 OpenGL 着色器程序（由 {@link EngineShaderProgram#apply()} 调用）。 */
    void uploadIfDirty() {
        if (this.dummy || !this.dirty || this.location < 0) {
            return;
        }
        this.dirty = false;
        switch (this.type) {
            case TYPE_INT1 -> GL20.glUniform1i(this.location, this.intValues[0]);
            case TYPE_INT2 -> GL20.glUniform2i(this.location, this.intValues[0], this.intValues[1]);
            case TYPE_INT3 -> GL20.glUniform3i(this.location, this.intValues[0], this.intValues[1], this.intValues[2]);
            case TYPE_INT4 -> {
                SCRATCH_INTS.clear();
                SCRATCH_INTS.put(this.intValues, 0, 4).flip();
                GL20.glUniform4iv(this.location, SCRATCH_INTS);
            }
            case TYPE_FLOAT1 -> GL20.glUniform1f(this.location, this.floatValues[0]);
            case TYPE_FLOAT2 -> GL20.glUniform2f(this.location, this.floatValues[0], this.floatValues[1]);
            case TYPE_FLOAT3 -> GL20.glUniform3f(this.location, this.floatValues[0], this.floatValues[1], this.floatValues[2]);
            case TYPE_FLOAT4 -> GL20.glUniform4f(
                    this.location, this.floatValues[0], this.floatValues[1], this.floatValues[2], this.floatValues[3]
            );
            case TYPE_MAT2 -> {
                SCRATCH_FLOATS.clear();
                SCRATCH_FLOATS.put(this.floatValues, 0, 4).flip();
                GL20.glUniformMatrix2fv(this.location, false, SCRATCH_FLOATS);
            }
            case TYPE_MAT3 -> {
                SCRATCH_FLOATS.clear();
                SCRATCH_FLOATS.put(this.floatValues, 0, 9).flip();
                GL20.glUniformMatrix3fv(this.location, false, SCRATCH_FLOATS);
            }
            case TYPE_MAT4 -> {
                SCRATCH_FLOATS.clear();
                SCRATCH_FLOATS.put(this.floatValues, 0, 16).flip();
                GL20.glUniformMatrix4fv(this.location, false, SCRATCH_FLOATS);
            }
            default -> {
            }
        }
    }
}
