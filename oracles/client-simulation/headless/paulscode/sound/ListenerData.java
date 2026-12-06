package paulscode.sound;

/** Headless stub matching {@code paulscode.sound.ListenerData}. */
public class ListenerData {
  public Vector3D position;
  public Vector3D lookAt;
  public Vector3D up;
  public float angle;

  public ListenerData() {
    position = new Vector3D(0.0F, 0.0F, 0.0F);
    lookAt = new Vector3D(0.0F, 0.0F, -1.0F);
    up = new Vector3D(0.0F, 1.0F, 0.0F);
    angle = 0.0F;
  }

  public ListenerData(float px, float py, float pz, float lx, float ly, float lz,
      float ux, float uy, float uz, float a) {
    position = new Vector3D(px, py, pz);
    lookAt = new Vector3D(lx, ly, lz);
    up = new Vector3D(ux, uy, uz);
    angle = a;
  }

  public ListenerData(Vector3D p, Vector3D l, Vector3D u, float a) {
    position = p.clone();
    lookAt = l.clone();
    up = u.clone();
    angle = a;
  }

  public void setPosition(float x, float y, float z) {
    position.x = x;
    position.y = y;
    position.z = z;
  }

  public void setPosition(Vector3D p) {
    setPosition(p.x, p.y, p.z);
  }

  public void setOrientation(float lx, float ly, float lz, float ux, float uy, float uz) {
    lookAt.x = lx;
    lookAt.y = ly;
    lookAt.z = lz;
    up.x = ux;
    up.y = uy;
    up.z = uz;
  }

  public void setOrientation(Vector3D l, Vector3D u) {
    setOrientation(l.x, l.y, l.z, u.x, u.y, u.z);
  }

  public void setAngle(float a) {
    angle = a;
    lookAt.x = -1.0F * (float) Math.sin(angle);
    lookAt.z = -1.0F * (float) Math.cos(angle);
  }
}
