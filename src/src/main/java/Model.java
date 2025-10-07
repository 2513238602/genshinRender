import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;

import java.io.*;
import java.nio.*;
import java.util.*;
import static org.lwjgl.opengl.GL33C.*;

public class Model implements AutoCloseable {
    // 内部类：材质
    public static class Material implements AutoCloseable {
        public float kdR, kdG, kdB; // 漫反射颜色
        public Texture texture;     // 漫反射纹理

        @Override
        public void close() {
            if (texture != null) {
                texture.close();
            }
        }
    }

    // 内部类：纹理
    public static class Texture implements AutoCloseable {
        public final int id;
        public final int width, height;

        public Texture(String resPath) throws IOException {
            byte[] bytes = readAllBytes(resPath);
            ByteBuffer buf = ByteBuffer.allocateDirect(bytes.length).put(bytes).flip();

            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer w = stack.mallocInt(1);
                IntBuffer h = stack.mallocInt(1);
                IntBuffer comp = stack.mallocInt(1);
                ByteBuffer img = STBImage.stbi_load_from_memory(buf, w, h, comp, 4);
                if (img == null) {
                    throw new IOException("Failed to load image: " + STBImage.stbi_failure_reason());
                }

                id = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, id);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w.get(0), h.get(0), 0,
                        GL_RGBA, GL_UNSIGNED_BYTE, img);
                glGenerateMipmap(GL_TEXTURE_2D);

                // 设置纹理过滤参数
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);

                STBImage.stbi_image_free(img);
                width = w.get(0);
                height = h.get(0);
            }
        }

        public void bind(int unit) {
            if (unit < 0 || unit > 31) {
                throw new IllegalArgumentException("Texture unit out of range: " + unit);
            }
            glActiveTexture(GL_TEXTURE0 + unit);
            glBindTexture(GL_TEXTURE_2D, id);
        }

        @Override
        public void close() {
            glDeleteTextures(id);
        }

        private static byte[] readAllBytes(String resPath) throws IOException {
            try (InputStream is = Model.class.getClassLoader().getResourceAsStream(resPath);
                 ByteArrayOutputStream os = new ByteArrayOutputStream()) {

                if (is == null) {
                    throw new FileNotFoundException("Resource not found: " + resPath);
                }

                byte[] buffer = new byte[4096];
                int bytesRead;
                while ((bytesRead = is.read(buffer)) != -1) {
                    os.write(buffer, 0, bytesRead);
                }
                return os.toByteArray();
            }
        }
    }

    // 内部类：网格
    public static class Mesh implements AutoCloseable {
        private final int vao, vbo, ebo;
        private final int vertexCount;
        private final boolean indexed;
        private final float[] aabbMin = new float[3];
        private final float[] aabbMax = new float[3];

        public Mesh(float[] interleaved, int[] indices, boolean hasNormal, boolean hasUV) {
            computeBounds(interleaved, hasNormal, hasUV);

            // 初始化VAO
            vao = glGenVertexArrays();
            glBindVertexArray(vao);

            // 处理顶点缓冲
            vbo = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, vbo);

            FloatBuffer vertexBuffer = BufferUtils.createFloatBuffer(interleaved.length);
            vertexBuffer.put(interleaved).flip();
            glBufferData(GL_ARRAY_BUFFER, vertexBuffer, GL_STATIC_DRAW);

            // 计算步长
            int stride = 3 * Float.BYTES;
            if (hasNormal) stride += 3 * Float.BYTES;
            if (hasUV) stride += 2 * Float.BYTES;

            // 位置属性 (location 0)
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0);

            int offset = 3 * Float.BYTES;

            // 法向量属性 (location 1)
            if (hasNormal) {
                glEnableVertexAttribArray(1);
                glVertexAttribPointer(1, 3, GL_FLOAT, false, stride, offset);
                offset += 3 * Float.BYTES;
            }

            // 纹理坐标属性 (location 2)
            if (hasUV) {
                glEnableVertexAttribArray(2);
                glVertexAttribPointer(2, 2, GL_FLOAT, false, stride, offset);
            }

            // 处理索引缓冲
            if (indices != null && indices.length > 0) {
                ebo = glGenBuffers();
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);

                IntBuffer indexBuffer = BufferUtils.createIntBuffer(indices.length);
                indexBuffer.put(indices).flip();
                glBufferData(GL_ELEMENT_ARRAY_BUFFER, indexBuffer, GL_STATIC_DRAW);

                vertexCount = indices.length;
                indexed = true;
            } else {
                ebo = 0;
                vertexCount = interleaved.length / (3 + (hasNormal ? 3 : 0) + (hasUV ? 2 : 0));
                indexed = false;
            }

            // 解绑
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            if (indexed) {
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
            }
        }

        public float[] getCenter() {
            return new float[]{
                    (aabbMin[0] + aabbMax[0]) / 2,
                    (aabbMin[1] + aabbMax[1]) / 2,
                    (aabbMin[2] + aabbMax[2]) / 2
            };
        }

        public float getMaxExtent() {
            return max(aabbMax[0] - aabbMin[0],
                    max(aabbMax[1] - aabbMin[1],
                            aabbMax[2] - aabbMin[2]));
        }

        private static float max(float a, float b) {
            return Math.max(a, b);
        }

        private void computeBounds(float[] interleaved, boolean hasNormal, boolean hasUV) {
            // 计算步长：位置(3) + 法向量(3,可选) + 纹理坐标(2,可选)
            int stride = 3 + (hasNormal ? 3 : 0) + (hasUV ? 2 : 0);

            // 初始化边界
            Arrays.fill(aabbMin, Float.POSITIVE_INFINITY);
            Arrays.fill(aabbMax, Float.NEGATIVE_INFINITY);

            // 遍历所有顶点，更新边界
            for (int i = 0; i < interleaved.length; i += stride) {
                float x = interleaved[i];
                float y = interleaved[i + 1];
                float z = interleaved[i + 2];

                aabbMin[0] = Math.min(aabbMin[0], x);
                aabbMin[1] = Math.min(aabbMin[1], y);
                aabbMin[2] = Math.min(aabbMin[2], z);

                aabbMax[0] = Math.max(aabbMax[0], x);
                aabbMax[1] = Math.max(aabbMax[1], y);
                aabbMax[2] = Math.max(aabbMax[2], z);
            }
        }

        public void bind() {
            glBindVertexArray(vao);
            if (indexed) {
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
            }
        }

        public void draw() {
            if (indexed) {
                glDrawElements(GL_TRIANGLES, vertexCount, GL_UNSIGNED_INT, 0);
            } else {
                glDrawArrays(GL_TRIANGLES, 0, vertexCount);
            }
        }

        public void unbind() {
            glBindVertexArray(0);
            if (indexed) {
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
            }
        }

        @Override
        public void close() {
            glDeleteVertexArrays(vao);
            glDeleteBuffers(vbo);
            if (indexed) {
                glDeleteBuffers(ebo);
            }
        }
    }

    // 模型部件
    public static class Part {
        public final Mesh mesh;
        public final Material material;

        public Part(Mesh m, Material mat) {
            if (m == null) throw new IllegalArgumentException("Mesh cannot be null");
            mesh = m;
            material = mat;
        }
    }

    public final List<Part> parts = new ArrayList<>();

    public static Model load(String objPath, boolean flipV) throws Exception {
        Model model = new Model();

        // 设置STB图像垂直翻转
        STBImage.stbi_set_flip_vertically_on_load(flipV);

        // 这里应该实现完整的OBJ/MTL解析逻辑
        // 以下是基本框架示例：
        /*
        // 1. 读取OBJ文件
        List<String> lines = readAllLines(objPath);

        // 2. 解析顶点、纹理坐标、法向量
        List<Vector3f> vertices = new ArrayList<>();
        List<Vector2f> texCoords = new ArrayList<>();
        List<Vector3f> normals = new ArrayList<>();

        // 3. 解析面信息
        List<Integer> indices = new ArrayList<>();
        // ... 解析逻辑 ...

        // 4. 创建材质
        Material material = new Material();
        material.kdR = 0.8f;
        material.kdG = 0.8f;
        material.kdB = 0.8f;
        // material.texture = new Texture("textures/diffuse.png");

        // 5. 构建交错顶点数据
        float[] interleavedData = ...; // 组装顶点数据

        // 6. 创建网格并添加到模型
        Mesh mesh = new Mesh(interleavedData, indices.stream().mapToInt(i -> i).toArray(), true, true);
        model.add(new Part(mesh, material));
        */

        return model;
    }

    private static List<String> readAllLines(String path) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(Model.class.getClassLoader().getResourceAsStream(path)))) {

            List<String> lines = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line.trim());
            }
            return lines;
        }
    }

    public void add(Part part) {
        if (part == null) throw new IllegalArgumentException("Part cannot be null");
        parts.add(part);
    }

    @Override
    public void close() {
        parts.forEach(p -> {
            p.mesh.close();
            if (p.material != null) {
                p.material.close();
            }
        });
    }
}
