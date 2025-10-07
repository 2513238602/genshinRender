import org.lwjgl.system.MemoryStack;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Paths;
import static org.lwjgl.opengl.GL33C.*;

public class Shader {
    private final int programId;

    public Shader(String vertexPath, String fragmentPath) throws Exception {
        String vsSrc = new String(Files.readAllBytes(Paths.get(vertexPath)));
        String fsSrc = new String(Files.readAllBytes(Paths.get(fragmentPath)));

        int vs = compile(GL_VERTEX_SHADER, vsSrc);
        int fs = compile(GL_FRAGMENT_SHADER, fsSrc);

        programId = glCreateProgram();
        glAttachShader(programId, vs);
        glAttachShader(programId, fs);
        glLinkProgram(programId);

        if (glGetProgrami(programId, GL_LINK_STATUS) == GL_FALSE) {
            throw new Exception("Shader link failed: " + glGetProgramInfoLog(programId));
        }
        glDeleteShader(vs);
        glDeleteShader(fs);
    }

    private int compile(int type, String src) {
        int id = glCreateShader(type);
        glShaderSource(id, src);
        glCompileShader(id);
        if (glGetShaderi(id, GL_COMPILE_STATUS) == GL_FALSE) {
            throw new RuntimeException("Shader compile failed: " + glGetShaderInfoLog(id));
        }
        return id;
    }

    public void use() { glUseProgram(programId); }
    public static void unbind() { glUseProgram(0); }
    public void dispose() { glDeleteProgram(programId); }

    // Uniform 设置方法（保留原功能）
    private int getLocation(String name) {
        int loc = glGetUniformLocation(programId, name);
        if (loc < 0) throw new IllegalArgumentException("Uniform not found: " + name);
        return loc;
    }

    public void set1i(String name, int v) { glUniform1i(getLocation(name), v); }
    public void set3f(String name, float x, float y, float z) { glUniform3f(getLocation(name), x, y, z); }
    public void setMat4(String name, float[] m16) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer fb = stack.mallocFloat(16).put(m16).flip();
            glUniformMatrix4fv(getLocation(name), false, fb);
        }
    }
}