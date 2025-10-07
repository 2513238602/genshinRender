import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL33C.*;

public class Main {
    private static final String OBJ_PATH = "asserts/Losalia/Losalia.obj";
    private static final boolean FLIP_V = true;

    public static void main(String[] args) throws Exception {
        Render render = new Render(1280, 800);
        render.init("Model Viewer");

        // 从 shader 文件夹加载着色器
        Shader shader = new Shader("src/main/resources/shader/vertex.glsl", "src/main/resources/shader/fragment.glsl");
        shader.use();
        shader.set1i("uAlbedo", 0);
        Shader.unbind();

        // 加载模型
        Model model = Model.load(OBJ_PATH, FLIP_V);

        // 初始化相机
        Camera camera = new Camera(render.getWindow());
        // 计算模型包围盒并调整相机（简化版）
        float[] center = model.parts.get(0).mesh.getCenter();
        float radius = model.parts.get(0).mesh.getMaxExtent();
        camera.frameMesh(center[0], center[1], center[2], radius);

        // 线框切换快捷键
        boolean[] wire = {false};
        glfwSetKeyCallback(render.getWindow(), (w, key, sc, action, mods) -> {
            if (key == GLFW_KEY_F2 && action == GLFW_PRESS) {
                wire[0] = !wire[0];
                glPolygonMode(GL_FRONT_AND_BACK, wire[0] ? GL_LINE : GL_FILL);
            } else if (key == GLFW_KEY_ESCAPE && action == GLFW_PRESS) {
                glfwSetWindowShouldClose(w, true);
            }
        });

        // 主循环
        while (!render.shouldClose()) {
            camera.update();
            render.beginFrame();

            shader.use();
            shader.setMat4("uMVP", camera.getViewProjection());

            for (Model.Part part : model.parts) {
                Model.Material mat = part.material;
                if (mat != null) {
                    shader.set3f("uColor", mat.kdR, mat.kdG, mat.kdB);
                    if (mat.texture != null) {
                        shader.set1i("uUseTex", 1);
                        mat.texture.bind(0);
                    } else {
                        shader.set1i("uUseTex", 0);
                    }
                }
                part.mesh.bind();
                part.mesh.draw();
                part.mesh.unbind();
            }

            Shader.unbind();
            render.endFrame();
        }

        // 清理资源
        model.close();
        shader.dispose();
        render.cleanup();
    }
}