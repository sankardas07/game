import javax.swing.*;
import javax.sound.sampled.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.imageio.ImageIO;

/**
 * RIFT FRONTIER - an original, offline, animated third-person 3D survival game.
 * Requires Java 17+; no external engine, assets, libraries or sound files.
 * Run: java RiftFrontier.java
 */
public class RiftFrontier extends JPanel implements ActionListener {
    static final int W = 1000, H = 650;
    static final double FOCAL = 650, CX = W / 2.0, CY = H * .49;
    static final double PITCH = 0.20, CP = Math.cos(PITCH), SP = Math.sin(PITCH);
    static final Color TEAL = new Color(88, 226, 201);
    static final Color ORANGE = new Color(249, 177, 91);
    static final Color RED = new Color(242, 102, 85);
    static final Color INK = new Color(13, 25, 35);
    static final Color WHITE = new Color(240, 248, 247);
    final Random rng = new Random(42);
    final javax.swing.Timer timer = new javax.swing.Timer(16, this);
    final boolean[] keys = new boolean[1024];
    final List<Enemy> enemies = new ArrayList<>();
    final List<Obstacle> obstacles = new ArrayList<>();
    final List<Pickup> pickups = new ArrayList<>();
    final List<Tracer> tracers = new ArrayList<>();
    final List<Particle> particles = new ArrayList<>();
    final List<Face> ground = new ArrayList<>(), faces = new ArrayList<>();
    final Sound sound;
    double px, pz, yaw, facing, hp, zone, elapsed, gait, recoil, damage, noticeTime;
    double cx, cz, sin, cos, camY;
    int ammo, reserve, kills, cooldown, reloadTicks, aimX = W/2, aimY = H/2;
    int dragX, dragY, tick;
    boolean started, ended, won, paused, firing, turning, moving;
    String notice = "";

    static class Vec {
        double x,y,z;
        Vec(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
    }
    static class Face {
        double depth; Polygon p; Color color;
        Face(double depth,Polygon p,Color color){this.depth=depth;this.p=p;this.color=color;}
    }
    static class Enemy {
        double x,z,angle,step,hp=70,flash;
        int delay;
        Enemy(double x,double z,int delay){this.x=x;this.z=z;this.delay=delay;}
    }
    static class Obstacle {
        double x,z,w,d,h; int type;
        Obstacle(double x,double z,double w,double d,double h,int type){
            this.x=x;this.z=z;this.w=w;this.d=d;this.h=h;this.type=type;
        }
    }
    static class Pickup {
        double x,z; boolean medical;
        Pickup(double x,double z,boolean medical){this.x=x;this.z=z;this.medical=medical;}
    }
    static class Tracer {
        Vec a,b; int life; boolean ally;
        Tracer(Vec a,Vec b,boolean ally){this.a=a;this.b=b;this.ally=ally;life=6;}
    }
    static class Particle {
        double x,y,z,vx,vy,vz; int life; Color c;
        Particle(double x,double y,double z,Random r,Color c){
            this.x=x;this.y=y;this.z=z;this.c=c;
            vx=(r.nextDouble()-.5)*.18;vy=r.nextDouble()*.16+.025;
            vz=(r.nextDouble()-.5)*.18;life=12+r.nextInt(14);
        }
    }

    RiftFrontier(boolean live) {
        sound = new Sound(!live);
        setPreferredSize(new Dimension(W,H));
        setFocusable(true);
        setBackground(INK);
        setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        addKeyListener(new KeyAdapter(){
            @Override public void keyPressed(KeyEvent e){
                int k=e.getKeyCode();
                boolean fresh=k<keys.length&&!keys[k];
                if(k<keys.length)keys[k]=true;
                if(!fresh)return;
                if(k==KeyEvent.VK_ENTER&&(!started||ended))startGame();
                if(k==KeyEvent.VK_ESCAPE&&started&&!ended){paused=!paused;firing=false;}
                if(k==KeyEvent.VK_M){sound.muted=!sound.muted;message(sound.muted?"Sound muted":"Sound enabled");}
                if(k==KeyEvent.VK_R&&started&&!ended&&!paused)reload();
            }
            @Override public void keyReleased(KeyEvent e){
                int k=e.getKeyCode();if(k<keys.length)keys[k]=false;
            }
        });
        addMouseListener(new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){
                requestFocusInWindow();
                aimX=e.getX();aimY=e.getY();
                if(!started||ended){if(SwingUtilities.isLeftMouseButton(e))startGame();return;}
                if(paused){if(SwingUtilities.isLeftMouseButton(e))paused=false;return;}
                if(SwingUtilities.isRightMouseButton(e)){
                    turning=true;dragX=e.getX();dragY=e.getY();
                }
                if(SwingUtilities.isLeftMouseButton(e))firing=true;
            }
            @Override public void mouseReleased(MouseEvent e){
                if(SwingUtilities.isLeftMouseButton(e))firing=false;
                if(SwingUtilities.isRightMouseButton(e))turning=false;
            }
        });
        addMouseMotionListener(new MouseMotionAdapter(){
            @Override public void mouseMoved(MouseEvent e){aimX=e.getX();aimY=e.getY();}
            @Override public void mouseDragged(MouseEvent e){
                if(turning){yaw+=(e.getX()-dragX)*.006;dragX=e.getX();dragY=e.getY();}
                aimX=e.getX();aimY=e.getY();
            }
        });
        addFocusListener(new FocusAdapter(){
            @Override public void focusLost(FocusEvent e){
                Arrays.fill(keys,false);firing=turning=false;
            }
        });
        reset();
        if(live)timer.start();
    }
    void reset(){
        rng.setSeed(42);
        px=0;pz=-4;yaw=0;facing=0;hp=100;zone=59;elapsed=0;
        ammo=24;reserve=120;kills=cooldown=reloadTicks=tick=0;
        recoil=damage=noticeTime=gait=0;
        firing=turning=paused=ended=won=moving=false;
        notice="";aimX=W/2;aimY=H/2-15;
        enemies.clear();obstacles.clear();pickups.clear();tracers.clear();particles.clear();
        // Original low-poly woodland outpost: roads, cabins, boulders, trees and supply boxes.
        obstacles.add(new Obstacle(-13,15,7,7,4.3,1));
        obstacles.add(new Obstacle(14,25,8,7,4.6,1));
        obstacles.add(new Obstacle(25,-11,7,8,4,1));
        obstacles.add(new Obstacle(-27,-17,8,7,4.3,1));
        obstacles.add(new Obstacle(-5,9,2.4,2.4,1.5,0));
        obstacles.add(new Obstacle(6,16,2.8,2.6,1.8,0));
        obstacles.add(new Obstacle(8,-12,2.5,2.5,1.7,0));
        obstacles.add(new Obstacle(-13,-6,3.2,2.4,1.9,0));
        obstacles.add(new Obstacle(2,29,3.1,2.2,1.8,0));
        obstacles.add(new Obstacle(-17,35,3.4,3,1.8,0));
        for(int i=0;i<40;i++){
            double x=rng.nextDouble()*136-68,z=rng.nextDouble()*136-68;
            if(Math.hypot(x,z)<12||Math.abs(x)<5||Math.abs(z-12)<4||blocked(x,z,.8))continue;
            obstacles.add(new Obstacle(x,z,1.15,1.15,4.1+rng.nextDouble()*1.8,2));
        }
        for(int i=0;i<13;i++){
            double x=rng.nextDouble()*112-56,z=rng.nextDouble()*112-56;
            if(Math.hypot(x,z)<12||Math.abs(x)<4||blocked(x,z,1.2))continue;
            obstacles.add(new Obstacle(x,z,2.1,1.7,1.0+rng.nextDouble()*.5,3));
        }
        double[][] positions={{-1,18},{11,14},{-18,7},{22,-4},{-17,-19},{5,-24},{27,21},{-26,26},{35,4},{-30,-4}};
        for(int i=0;i<positions.length;i++){
            double x=positions[i][0],z=positions[i][1];
            if(blocked(x,z,.6)){x+=3;z+=3;}
            enemies.add(new Enemy(x,z,130+i*18));
        }
        pickups.add(new Pickup(-3,4,true));pickups.add(new Pickup(5,2,false));
        pickups.add(new Pickup(-8,23,true));pickups.add(new Pickup(19,5,false));
        pickups.add(new Pickup(5,-20,true));pickups.add(new Pickup(-24,-6,false));
        camera();
    }
    void startGame(){
        reset();started=true;message("Stay inside the safe zone");sound.play("start");
    }
    void message(String s){notice=s;noticeTime=2.7;}
    boolean key(int k){return k>=0&&k<keys.length&&keys[k];}
    double clamp(double n,double a,double b){return Math.max(a,Math.min(b,n));}
    boolean blocked(double x,double z,double pad){
        for(Obstacle o:obstacles){
            if(Math.abs(x-o.x)<o.w*.5+pad&&Math.abs(z-o.z)<o.d*.5+pad)return true;
        }
        return false;
    }
    boolean clearLine(double ax,double az,double bx,double bz){
        double dist=Math.hypot(bx-ax,bz-az);
        int steps=Math.max(1,(int)(dist/.35));
        for(int i=1;i<steps;i++){
            double k=i/(double)steps;
            if(blocked(ax+(bx-ax)*k,az+(bz-az)*k,.02))return false;
        }
        return true;
    }
    @Override public void actionPerformed(ActionEvent e){
        if(started&&!ended&&!paused)updateGame();
        repaint();
    }
    void updateGame(){
        tick++;elapsed+=.016;
        if(noticeTime>0)noticeTime-=.016;
        if(recoil>0)recoil*=.80;
        if(damage>0)damage*=.90;
        if(key(KeyEvent.VK_LEFT)||key(KeyEvent.VK_Q))yaw-=.038;
        if(key(KeyEvent.VK_RIGHT)||key(KeyEvent.VK_E))yaw+=.038;
        yaw=Math.atan2(Math.sin(yaw),Math.cos(yaw));
        double f=(key(KeyEvent.VK_W)||key(KeyEvent.VK_UP)?1:0)-(key(KeyEvent.VK_S)||key(KeyEvent.VK_DOWN)?1:0);
        double s=(key(KeyEvent.VK_D)?1:0)-(key(KeyEvent.VK_A)?1:0);
        double len=Math.hypot(f,s);
        moving=len>0;
        if(moving){
            boolean sprint=key(KeyEvent.VK_SHIFT);
            double speed=sprint?.153:.095;
            double dx=(Math.sin(yaw)*f+Math.cos(yaw)*s)/len*speed;
            double dz=(Math.cos(yaw)*f-Math.sin(yaw)*s)/len*speed;
            double nx=clamp(px+dx,-70,70),nz=clamp(pz+dz,-70,70);
            if(!blocked(nx,pz,.38))px=nx;
            if(!blocked(px,nz,.38))pz=nz;
            facing=Math.atan2(dx,dz);
            gait+=sprint?.36:.25;
            if(tick%(sprint?14:22)==0)sound.play("step");
        }else{
            gait*=.78;
            facing=yaw;
        }
        camera();
        if(cooldown>0)cooldown--;
        if(reloadTicks>0&&--reloadTicks==0){
            int need=Math.min(24-ammo,reserve);ammo+=need;reserve-=need;
            sound.play("ready");message("Reloaded");
        }
        if((firing||key(KeyEvent.VK_SPACE))&&cooldown==0&&reloadTicks==0){
            if(ammo>0)shoot();else reload();
        }
        // The circular safe zone slowly contracts.
        if(elapsed>10)zone=Math.max(11,59-(elapsed-10)*.52);
        if(Math.hypot(px,pz)>zone){hp-=.095;damage=.13;}
        Iterator<Pickup> pit=pickups.iterator();
        while(pit.hasNext()){
            Pickup p=pit.next();
            if(Math.hypot(px-p.x,pz-p.z)<1.15&&(!p.medical||hp<99)){
                if(p.medical){hp=Math.min(100,hp+35);message("Health +35");}
                else{reserve+=54;message("Ammo +54");}
                sound.play("pickup");pit.remove();
            }
        }
        for(Enemy e:enemies){
            if(e.hp<=0)continue;
            double dist=Math.hypot(px-e.x,pz-e.z);
            e.angle=Math.atan2(px-e.x,pz-e.z);
            if(e.flash>0)e.flash*=.8;
            boolean safe=Math.hypot(e.x,e.z)<zone-2;
            boolean movingEnemy=dist>9||!safe;
            if(movingEnemy){
                double tx=safe?px:0,tz=safe?pz:0;
                double a=Math.atan2(tx-e.x,tz-e.z);
                double speed=dist<5?.035:.060;
                boolean moved=false;
                for(double offset:new double[]{0,.75,-.75,1.5,-1.5,2.3}){
                    double dx=Math.sin(a+offset)*speed,dz=Math.cos(a+offset)*speed;
                    if(!blocked(e.x+dx,e.z+dz,.44)){
                        e.x+=dx;e.z+=dz;e.step+=.21;moved=true;break;
                    }
                }
                if(!moved)e.step*=.8;
            }else e.step*=.80;
            if(!safe)e.hp-=.085;
            if(e.delay>0)e.delay--;
            if(e.delay<=0&&dist<32&&clearLine(e.x,e.z,px,pz)){
                e.delay=120+rng.nextInt(100);e.flash=1;
                boolean hit=rng.nextDouble()<(dist<12?.70:.30);
                double tx=px+(hit?0:(rng.nextDouble()-.5)*4);
                double tz=pz+(hit?0:(rng.nextDouble()-.5)*4);
                tracers.add(new Tracer(new Vec(e.x,1.22,e.z),new Vec(tx,1.12,tz),false));
                sound.play("enemy");
                if(hit){hp-=5;damage=.8;sound.play("hurt");}
            }
        }
        enemies.removeIf(e->e.hp<=0);
        tracers.removeIf(t->--t.life<=0);
        Iterator<Particle> it=particles.iterator();
        while(it.hasNext()){
            Particle p=it.next();p.x+=p.vx;p.y+=p.vy;p.z+=p.vz;p.vy-=.012;
            if(--p.life<=0||p.y<0)it.remove();
        }
        if(hp<=0||enemies.isEmpty()){
            hp=Math.max(0,hp);ended=true;won=hp>0&&enemies.isEmpty();firing=false;
            sound.play(won?"win":"lose");
        }
    }
    void reload(){
        if(reloadTicks>0)return;
        if(ammo>=24){message("Magazine full");return;}
        if(reserve==0){message("No spare ammo - find supplies");cooldown=30;return;}
        reloadTicks=75;message("Reloading...");sound.play("reload");
    }
    void camera(){
        sin=Math.sin(yaw);cos=Math.cos(yaw);
        cx=px-sin*6.1;cz=pz-cos*6.1;camY=3.6;
    }
    Vec view(Vec p){
        double dx=p.x-cx,dz=p.z-cz,dy=p.y-camY;
        double f=dx*sin+dz*cos;
        return new Vec(dx*cos-dz*sin,dy*CP+f*SP,f*CP-dy*SP);
    }
    Point project(Vec p){
        Vec v=view(p);
        if(v.z<.22)return null;
        return new Point((int)Math.round(CX+v.x*FOCAL/v.z),(int)Math.round(CY-v.y*FOCAL/v.z));
    }
    Enemy target(){
        Enemy best=null;double bestScore=Double.POSITIVE_INFINITY;
        for(Enemy e:enemies){
            if(e.hp<=0||Math.hypot(e.x-px,e.z-pz)>48)continue;
            Point p=project(new Vec(e.x,1.12,e.z));
            Point head=project(new Vec(e.x,1.92,e.z));
            Vec v=view(new Vec(e.x,1,e.z));
            if(p==null||head==null)continue;
            double half=Math.max(12,FOCAL*.38/v.z);
            double vertical=Math.max(15,Math.abs(p.y-head.y)+8);
            double ex=(aimX-p.x)/(half+15),ey=(aimY-p.y)/vertical;
            double score=ex*ex+ey*ey;
            if(score<1.35&&score<bestScore&&clearLine(px,pz,e.x,e.z)){best=e;bestScore=score;}
        }
        return best;
    }
    void shoot(){
        ammo--;cooldown=8;recoil=1;sound.play("shot");
        Enemy e=target();
        double aimAngle=yaw+Math.atan((aimX-CX)/FOCAL);
        Vec end;
        if(e!=null){
            aimAngle=Math.atan2(e.x-px,e.z-pz);
            e.hp-=24;
            e.flash=1;
            end=new Vec(e.x,1.25,e.z);
            for(int i=0;i<8;i++)particles.add(new Particle(e.x,1.2,e.z,rng,ORANGE));
            sound.play("hit");
            if(e.hp<=0){kills++;message("Opponent eliminated");}
        }else{
            double range=39;
            for(double d=1;d<range;d+=.4)
                if(blocked(px+Math.sin(aimAngle)*d,pz+Math.cos(aimAngle)*d,0)){range=d;break;}
            end=new Vec(px+Math.sin(aimAngle)*range,1.2,pz+Math.cos(aimAngle)*range);
        }
        facing=aimAngle;
        Vec muzzle=new Vec(px+Math.sin(facing)*.82,1.25,pz+Math.cos(facing)*.82);
        tracers.add(new Tracer(muzzle,end,true));
        for(int i=0;i<5;i++)particles.add(new Particle(muzzle.x,muzzle.y,muzzle.z,rng,ORANGE));
        if(ammo==0)message("Press R to reload");
    }
    static Color rgb(int r,int g,int b){return new Color(r,g,b);}
    Color shade(Color c,double n){
        return new Color((int)clamp(c.getRed()*n,0,255),(int)clamp(c.getGreen()*n,0,255),(int)clamp(c.getBlue()*n,0,255));
    }
    // Camera-space near-plane clipping keeps 3D polygons stable when walking close to objects.
    void poly(List<Face> list,Color c,Vec... pts){
        ArrayList<Vec> input=new ArrayList<>(),clipped=new ArrayList<>();
        for(Vec p:pts)input.add(view(p));
        final double near=.22;
        for(int i=0;i<input.size();i++){
            Vec a=input.get(i),b=input.get((i+1)%input.size());
            boolean ia=a.z>=near,ib=b.z>=near;
            if(ia)clipped.add(a);
            if(ia!=ib){
                double t=(near-a.z)/(b.z-a.z);
                clipped.add(new Vec(a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t,near));
            }
        }
        if(clipped.size()<3)return;
        Polygon p=new Polygon();double depth=0;
        for(Vec v:clipped){
            depth+=v.z;
            p.addPoint((int)clamp(CX+v.x*FOCAL/v.z,-10000,10000),
                       (int)clamp(CY-v.y*FOCAL/v.z,-10000,10000));
        }
        Rectangle bounds=p.getBounds();
        if(bounds.x>W||bounds.y>H||bounds.x+bounds.width<0||bounds.y+bounds.height<0)return;
        list.add(new Face(depth/clipped.size(),p,c));
    }
    Vec transform(double x,double y,double z,double ox,double oy,double oz,double angle){
        return new Vec(ox+x*Math.cos(angle)+z*Math.sin(angle),oy+y,oz-x*Math.sin(angle)+z*Math.cos(angle));
    }
    void box(double x,double y,double z,double w,double h,double d,double a,Color c){
        Vec[] p=new Vec[8];
        for(int i=0;i<8;i++)p[i]=transform((i&1)==0?-w/2:w/2,(i&2)==0?0:h,(i&4)==0?-d/2:d/2,x,y,z,a);
        poly(faces,shade(c,.80),p[0],p[2],p[3],p[1]);
        poly(faces,shade(c,.96),p[4],p[5],p[7],p[6]);
        poly(faces,shade(c,.65),p[0],p[4],p[6],p[2]);
        poly(faces,shade(c,.90),p[1],p[3],p[7],p[5]);
        poly(faces,shade(c,1.14),p[2],p[6],p[7],p[3]);
        poly(faces,shade(c,.55),p[0],p[1],p[5],p[4]);
    }
    void cone(double x,double y,double z,double radius,double h,Color c,int sides){
        Vec top=new Vec(x,y+h,z);
        for(int i=0;i<sides;i++){
            double a=2*Math.PI*i/sides,b=2*Math.PI*(i+1)/sides;
            poly(faces,shade(c,.76+.22*Math.cos(a-.9)),
                new Vec(x+Math.cos(a)*radius,y,z+Math.sin(a)*radius),
                new Vec(x+Math.cos(b)*radius,y,z+Math.sin(b)*radius),top);
        }
    }
    void drawObstacle(Obstacle o){
        if(o.type==2){
            box(o.x,0,o.z,.55,o.h*.58,.55,0,rgb(95,74,55));
            cone(o.x,o.h*.32,o.z,1.75,o.h*.65,rgb(48,104,73),8);
            cone(o.x,o.h*.56,o.z,1.28,o.h*.60,rgb(65,131,84),8);
        }else if(o.type==1){
            box(o.x,0,o.z,o.w,o.h*.78,o.d,0,rgb(141,153,144));
            box(o.x,o.h*.78,o.z,o.w+.45,.27,o.d+.45,0,rgb(66,95,99));
            Vec a=new Vec(o.x-o.w*.54,o.h*.81,o.z-o.d*.54);
            Vec b=new Vec(o.x+o.w*.54,o.h*.81,o.z-o.d*.54);
            Vec d=new Vec(o.x-o.w*.54,o.h*.81,o.z+o.d*.54);
            Vec e=new Vec(o.x+o.w*.54,o.h*.81,o.z+o.d*.54);
            Vec r1=new Vec(o.x,o.h+.18,o.z-o.d*.54),r2=new Vec(o.x,o.h+.18,o.z+o.d*.54);
            poly(faces,rgb(53,77,86),a,d,r2,r1);
            poly(faces,rgb(73,105,110),b,r1,r2,e);
            poly(faces,rgb(80,111,114),a,b,r1);poly(faces,rgb(57,90,99),d,r2,e);
            // Exterior detailing: door, contrasting trim, glass and dividing bars.
            for(int side:new int[]{-1,1}){
                double wall=o.z+side*(o.d/2+.025);
                box(o.x,0,wall,1.15,2.20,.14,0,rgb(58,75,80));
                box(o.x,2.20,wall,1.36,.11,.19,0,rgb(202,185,133));
                for(int off:new int[]{-1,1}){
                    double wx=o.x+off*o.w*.28;
                    box(wx,1.35,wall,1.23,1.05,.12,0,rgb(213,214,184));
                    box(wx,1.44,wall+side*.09,1.04,.86,.09,0,rgb(43,76,89));
                    box(wx,1.44,wall+side*.14,.06,.86,.055,0,rgb(172,198,194));
                }
            }
            for(int side:new int[]{-1,1}){
                double wall=o.x+side*(o.w/2+.02);
                box(wall,1.42,o.z,.13,1.0,1.5,0,rgb(209,211,180));
                box(wall+side*.08,1.51,o.z,.10,.82,1.3,0,rgb(45,76,84));
            }
        }else if(o.type==3){
            cone(o.x,0,o.z,o.w*.69,o.h,rgb(117,121,109),7);
        }else{
            box(o.x,0,o.z,o.w,o.h,o.d,0,rgb(170,137,80));
            box(o.x,o.h*.02,o.z,o.w+.04,o.h*.12,o.d+.04,0,rgb(74,92,88));
            box(o.x,o.h*.87,o.z,o.w+.04,o.h*.12,o.d+.04,0,rgb(74,92,88));
            for(int side:new int[]{-1,1})
                box(o.x+side*o.w*.32,o.h*.1,o.z,o.w*.10,o.h*.80,o.d+.065,0,rgb(101,95,70));
        }
    }
    void limb(double x,double z,double a,double side,double startY,double endY,double swing,Color c){
        Vec upper=transform(side,startY,0,x,0,z,a);
        Vec lower=transform(side,endY,swing,x,0,z,a);
        // Segmented human limbs animate by changing their 3D position.
        box((upper.x+lower.x)/2,endY,(upper.z+lower.z)/2,.21,startY-endY,.22+Math.abs(swing)*.55,a,c);
        Vec boot=transform(side,.05,swing+.08,x,0,z,a);
        box(boot.x,.05,boot.z,.24,.16,.42,a,rgb(35,46,51));
    }
    void fighter(double x,double z,double a,double phase,boolean player,boolean active,double flash){
        Color body=player?rgb(71,157,165):rgb(190,112,71);
        Color pants=player?rgb(46,67,81):rgb(80,69,67);
        if(flash>.2)body=shade(body,1.3);
        double s=active?Math.sin(phase)*.33:Math.sin(phase)*.09;
        double bob=active?Math.abs(Math.sin(phase))*.075:0;
        // Legs, boots, chest, shoulder armor, hands, head, helmet and compact blaster.
        limb(x,z,a,-.17,.82+bob,.10,s,pants);
        limb(x,z,a,.17,.82+bob,.10,-s,pants);
        box(x,.80+bob,z,.63,.62,.36,a,body);
        Vec pack=transform(0,.93+bob,-.24,x,0,z,a);
        box(pack.x,pack.y,pack.z,.49,.46,.22,a,player?rgb(39,83,89):rgb(86,52,45));
        for(int side:new int[]{-1,1}){
            Vec shoulder=transform(side*.40,1.20+bob,.02,x,0,z,a);
            box(shoulder.x,shoulder.y,shoulder.z,.23,.28,.26,a,shade(body,1.18));
            Vec forearm=transform(side*.37,1.05+bob,.21+side*s*.23,x,0,z,a);
            box(forearm.x,forearm.y,forearm.z,.19,.28,.33,a,rgb(68,78,84));
        }
        box(x,1.42+bob,z,.36,.36,.32,a,rgb(191,147,114));
        box(x,1.64+bob,z,.41,.22,.38,a,player?rgb(49,95,102):rgb(125,76,59));
        Vec visor=transform(0,1.64+bob,.20,x,0,z,a);
        box(visor.x,visor.y,visor.z,.31,.11,.065,a,rgb(21,43,54));
        Vec weapon=transform(.27,1.17+bob,.48,x,0,z,a);
        box(weapon.x,weapon.y,weapon.z,.15,.18,.64,a,rgb(30,42,49));
        if(flash>.22){
            Vec flashPoint=transform(.27,1.25+bob,.85,x,0,z,a);
            box(flashPoint.x,flashPoint.y,flashPoint.z,.19,.17,.25,a,ORANGE);
        }
    }
    void drawSkyGround(Graphics2D g){
        int horizon=(int)(CY-FOCAL*Math.tan(PITCH));
        g.setPaint(new GradientPaint(0,0,rgb(73,135,170),0,horizon+90,rgb(199,219,207)));
        g.fillRect(0,0,W,H);
        g.setColor(new Color(250,232,180,195));
        g.fillOval(765,48,76,76);
        // A distant ridge gives the map a natural horizon.
        for(int layer=0;layer<2;layer++){
            Polygon ridge=new Polygon();ridge.addPoint(0,horizon+55);
            for(int x=0;x<=W+10;x+=20){
                double t=x*.011+yaw*2;
                int y=(int)(horizon+10-layer*15-(14+layer*10)*Math.sin(t*1.2+layer)-13*Math.sin(t*2.9+.8));
                ridge.addPoint(x,y);
            }
            ridge.addPoint(W,horizon+80);ridge.addPoint(0,horizon+80);
            g.setColor(layer==0?rgb(90,137,140):rgb(121,161,157));g.fillPolygon(ridge);
        }
        g.setPaint(new GradientPaint(0,horizon,rgb(86,126,97),0,H,rgb(73,110,79)));
        g.fillRect(0,horizon+10,W,H-horizon-10);
        ground.clear();
        for(int x=-84;x<84;x+=8)for(int z=-84;z<84;z+=8){
            Color c=((x/8+z/8)&1)==0?rgb(93,137,84):rgb(86,130,79);
            if(Math.abs(x+4)<7||Math.abs(z+4-12)<4)c=rgb(139,145,116);
            if(Math.hypot(x+4,z+4)>zone)c=shade(c,.74);
            poly(ground,c,new Vec(x,0,z),new Vec(x+8,0,z),new Vec(x+8,0,z+8),new Vec(x,0,z+8));
        }
        ground.sort(Comparator.comparingDouble((Face f)->f.depth).reversed());
        for(Face f:ground){g.setColor(f.color);g.fillPolygon(f.p);}
        // Safe-zone ring drawn as bright world-space line segments.
        g.setStroke(new BasicStroke(2.6f));g.setColor(new Color(76,235,225,200));
        for(int i=0;i<120;i++){
            double a=i*Math.PI*2/120,b=(i+1)*Math.PI*2/120;
            line3(g,new Vec(zone*Math.cos(a),.04,zone*Math.sin(a)),new Vec(zone*Math.cos(b),.04,zone*Math.sin(b)));
        }
    }
    void line3(Graphics2D g,Vec a,Vec b){
        Vec av=view(a),bv=view(b);
        if(av.z<.22&&bv.z<.22)return;
        if(av.z<.22||bv.z<.22){
            double t=(.22-av.z)/(bv.z-av.z);
            Vec mid=new Vec(a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t,a.z+(b.z-a.z)*t);
            if(av.z<.22)a=mid;else b=mid;
        }
        Point p=project(a),q=project(b);
        if(p!=null&&q!=null)g.drawLine(p.x,p.y,q.x,q.y);
    }
    void shadow(Graphics2D g,double x,double z,double radiusX,double radiusZ){
        List<Face> tmp=new ArrayList<>();
        Vec[] ring=new Vec[14];
        for(int i=0;i<ring.length;i++){
            double a=i*Math.PI*2/ring.length;
            ring[i]=new Vec(x+Math.cos(a)*radiusX,.025,z+Math.sin(a)*radiusZ);
        }
        poly(tmp,new Color(14,34,26,65),ring);
        for(Face f:tmp){g.setColor(f.color);g.fillPolygon(f.p);}
    }
    void drawScene(Graphics2D g){
        camera();drawSkyGround(g);
        shadow(g,px,pz,.6,.48);
        for(Enemy e:enemies)shadow(g,e.x,e.z,.6,.48);
        for(Obstacle o:obstacles)shadow(g,o.x+.13,o.z+.18,o.w*.65,o.d*.64);
        faces.clear();
        for(Obstacle o:obstacles)drawObstacle(o);
        for(Pickup p:pickups){
            double h=.12+.09*Math.sin(tick*.08+p.x);
            Color c=p.medical?rgb(82,227,166):rgb(250,191,78);
            box(p.x,h,p.z,.75,.33,.55,tick*.018,c);
            box(p.x,h+.33,p.z,.25,.055,.25,0,WHITE);
        }
        for(Enemy e:enemies)fighter(e.x,e.z,e.angle,e.step,false,true,e.flash);
        fighter(px,pz,facing,gait,true,moving,recoil);
        for(Particle p:particles)box(p.x,p.y,p.z,.10,.10,.10,0,p.c);
        faces.sort(Comparator.comparingDouble((Face f)->f.depth).reversed());
        for(Face f:faces){g.setColor(f.color);g.fillPolygon(f.p);}
        for(Tracer t:tracers){
            g.setStroke(new BasicStroke(t.ally?3:2,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.setColor(t.ally?new Color(255,229,135,200):new Color(255,123,80,170));line3(g,t.a,t.b);
        }
        // Enemy silhouettes are visible only if not behind obstacles.
        for(Enemy e:enemies){
            if(!clearLine(px,pz,e.x,e.z))continue;
            Point p=project(new Vec(e.x,2.14,e.z));Vec v=view(new Vec(e.x,1,e.z));
            if(p==null||v.z>44)continue;
            int width=(int)clamp(FOCAL*.55/v.z,15,48);
            g.setColor(new Color(13,25,35,190));g.fillRoundRect(p.x-width/2,p.y-5,width,6,4,4);
            g.setColor(RED);g.fillRoundRect(p.x-width/2+1,p.y-4,(int)((width-2)*clamp(e.hp/70,0,1)),4,3,3);
        }
    }
    void text(Graphics2D g,String text,int x,int y,int size,Color color,boolean bold){
        g.setColor(color);g.setFont(new Font("SansSerif",bold?Font.BOLD:Font.PLAIN,size));g.drawString(text,x,y);
    }
    void centered(Graphics2D g,String text,int y,int size,Color color,boolean bold){
        g.setFont(new Font("SansSerif",bold?Font.BOLD:Font.PLAIN,size));g.setColor(color);
        g.drawString(text,(W-g.getFontMetrics().stringWidth(text))/2,y);
    }
    void panel(Graphics2D g,int x,int y,int w,int h){
        g.setColor(new Color(12,24,33,210));g.fillRoundRect(x,y,w,h,16,16);
        g.setColor(new Color(226,245,243,38));g.setStroke(new BasicStroke(1));g.drawRoundRect(x,y,w,h,16,16);
    }
    void hud(Graphics2D g){
        panel(g,18,18,244,86);text(g,"VITALS",32,42,12,TEAL,true);
        text(g,Math.round(hp)+" / 100",32,67,21,WHITE,true);
        g.setColor(rgb(45,66,70));g.fillRoundRect(32,78,215,10,9,9);
        g.setColor(hp<30?RED:TEAL);g.fillRoundRect(32,78,(int)(215*clamp(hp,0,100)/100),10,9,9);
        panel(g,366,18,268,62);
        text(g,"SURVIVORS",382,39,11,TEAL,true);text(g,(enemies.size()+1)+"  /  11",382,65,21,WHITE,true);
        text(g,"ELIMINATIONS",513,39,11,ORANGE,true);text(g,""+kills,513,65,21,WHITE,true);
        int mx=W-168,my=20,m=144;
        panel(g,mx-8,my-2,m+14,m+31);
        Shape old=g.getClip();g.clip(new java.awt.geom.RoundRectangle2D.Double(mx,my,m,m,12,12));
        g.setColor(rgb(49,79,68));g.fillRect(mx,my,m,m);
        double scale=m/144.0;
        g.setColor(new Color(90,210,194,80));g.drawOval((int)(mx+m/2-zone*scale),(int)(my+m/2-zone*scale),(int)(zone*2*scale),(int)(zone*2*scale));
        g.setColor(rgb(100,112,98));
        for(Obstacle o:obstacles)g.fillRect((int)(mx+m/2+o.x*scale),(int)(my+m/2-o.z*scale),3,3);
        for(Enemy e:enemies){g.setColor(RED);g.fillOval((int)(mx+m/2+e.x*scale-2),(int)(my+m/2-e.z*scale-2),5,5);}
        int qx=(int)(mx+m/2+px*scale),qy=(int)(my+m/2-pz*scale);
        g.setColor(TEAL);
        Polygon arrow=new Polygon();arrow.addPoint(qx+(int)(Math.sin(yaw)*8),qy-(int)(Math.cos(yaw)*8));
        arrow.addPoint(qx+(int)(Math.sin(yaw+2.45)*5),qy-(int)(Math.cos(yaw+2.45)*5));
        arrow.addPoint(qx+(int)(Math.sin(yaw-2.45)*5),qy-(int)(Math.cos(yaw-2.45)*5));g.fillPolygon(arrow);
        g.setClip(old);text(g,"SAFE ZONE  "+(int)zone+"m",mx+2,my+m+20,11,TEAL,true);
        panel(g,18,H-90,230,72);
        text(g,"FIELD BLASTER",32,H-64,12,TEAL,true);
        text(g,""+ammo,32,H-30,31,WHITE,true);text(g,"/ "+reserve,86,H-31,19,rgb(162,183,186),false);
        text(g,reloadTicks>0?"RELOADING": "R  RELOAD",150,H-32,11,ORANGE,true);
        panel(g,W-209,H-90,191,72);
        text(g,"TIME  "+(int)elapsed+"s",W-193,H-63,15,WHITE,true);
        text(g,sound.unavailable?"AUDIO UNAVAILABLE":"M   "+(sound.muted?"SOUND OFF":"SOUND ON"),W-193,H-35,13,TEAL,true);
        String n=Math.hypot(px,pz)>zone?"OUTSIDE SAFE ZONE":noticeTime>0?notice:"";
        if(!n.isEmpty())centered(g,n,H-110,17,Math.hypot(px,pz)>zone?RED:ORANGE,true);
        Enemy selected=target();
        g.setColor(selected!=null?ORANGE:WHITE);g.setStroke(new BasicStroke(2));
        int ax=aimX,ay=aimY;g.drawOval(ax-9,ay-9,18,18);
        g.drawLine(ax-15,ay,ax-6,ay);g.drawLine(ax+6,ay,ax+15,ay);
        g.drawLine(ax,ay-15,ax,ay-6);g.drawLine(ax,ay+6,ax,ay+15);
        g.fillOval(ax-1,ay-1,3,3);
        if(damage>.03){
            g.setColor(new Color(245,48,44,(int)(damage*85)));
            g.setStroke(new BasicStroke(22));g.drawRect(0,0,W,H);
        }
    }
    void overlay(Graphics2D g){
        g.setColor(new Color(7,17,25,205));g.fillRect(0,0,W,H);
        g.setColor(new Color(13,28,38,240));g.fillRoundRect(177,123,646,410,28,28);
        g.setColor(new Color(115,226,205,90));g.setStroke(new BasicStroke(1.2f));g.drawRoundRect(177,123,646,410,28,28);
        String title=!started?"RIFT FRONTIER":ended?(won?"LAST SURVIVOR":"MATCH OVER"):"PAUSED";
        centered(g,"OFFLINE SURVIVAL  /  3D ARENA",165,13,TEAL,true);
        centered(g,title,228,50,WHITE,true);
        centered(g,!started?"Outlast ten opponents and the closing frontier.":ended?
                "Eliminations: "+kills+"   |   Survived: "+(int)elapsed+" seconds":"Take a breath. Your match is on hold.",266,17,rgb(179,205,205),false);
        if(!started){
            centered(g,"WASD Move     Shift Sprint     Q/E or arrows Turn",319,15,WHITE,false);
            centered(g,"Mouse Aim     Click / Space Fire     R Reload",350,15,WHITE,false);
            centered(g,"Right-drag Turn camera     M Sound     Esc Pause",381,14,WHITE,false);
        }else if(ended){
            centered(g,won?"You held the frontier.":"Try picking up health and ammo before the zone closes.",340,16,TEAL,false);
        }
        g.setColor(TEAL);g.fillRoundRect(318,426,364,60,16,16);
        centered(g,!started?"ENTER  TO  DEPLOY":ended?"ENTER  TO  PLAY  AGAIN":"ESC  TO  RESUME",463,19,INK,true);
    }
    @Override protected void paintComponent(Graphics graphics){
        super.paintComponent(graphics);
        Graphics2D g=(Graphics2D)graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        drawScene(g);
        if(started)hud(g);
        if(!started||ended||paused)overlay(g);
        g.dispose();
    }

    // Original synthesized effects; no recordings or external assets needed.
    static class Sound {
        volatile boolean muted,unavailable;
        final Map<String,byte[]> effects=new HashMap<>();
        final ConcurrentLinkedQueue<byte[]> pending=new ConcurrentLinkedQueue<>();
        volatile boolean running;
        static final float RATE=22050;
        Sound(boolean silent){
            muted=silent;
            effects.put("shot",wave(.16,100,48,.62,.84));
            effects.put("enemy",wave(.12,150,75,.23,.8));
            effects.put("hit",wave(.09,820,220,.32,.17));
            effects.put("hurt",wave(.13,140,72,.30,.23));
            effects.put("step",wave(.07,95,35,.14,.68));
            effects.put("reload",wave(.22,510,170,.25,.58));
            effects.put("ready",wave(.10,380,620,.22,.15));
            effects.put("pickup",wave(.27,420,880,.26,.02));
            effects.put("start",wave(.32,160,470,.25,.06));
            effects.put("win",wave(.68,330,880,.26,.03));
            effects.put("lose",wave(.48,260,65,.27,.10));
        }
        static byte[] wave(double duration,double from,double to,double volume,double noise){
            int samples=(int)(RATE*duration);byte[] data=new byte[samples*2];
            Random r=new Random(55);double phase=0;
            for(int i=0;i<samples;i++){
                double t=i/(double)samples,env=Math.min(1,t*80)*Math.pow(1-t,2.5);
                phase+=2*Math.PI*(from+(to-from)*t)/RATE;
                double v=(Math.sin(phase)*(1-noise)+(r.nextDouble()*2-1)*noise)*env*volume;
                short n=(short)(v*32767);
                data[2*i]=(byte)n;data[2*i+1]=(byte)(n>>8);
            }
            return data;
        }
        static class Voice {
            byte[] data;int index;
            Voice(byte[] data){this.data=data;}
        }
        synchronized void play(String name){
            if(muted||unavailable)return;
            byte[] bytes=effects.get(name);
            if(bytes==null)return;
            if(pending.size()<24)pending.add(bytes);
            if(!running){
                running=true;
                Thread t=new Thread(this::mix,"rift-audio");t.setDaemon(true);t.start();
            }
        }
        void mix(){
            AudioFormat format=new AudioFormat(RATE,16,1,true,false);
            try(SourceDataLine line=AudioSystem.getSourceDataLine(format)){
                line.open(format,2048);line.start();
                byte[] buffer=new byte[512];
                ArrayList<Voice> voices=new ArrayList<>();
                while(true){
                    byte[] next;
                    while((next=pending.poll())!=null)voices.add(new Voice(next));
                    if(muted)voices.clear();
                    for(int i=0;i<buffer.length;i+=2){
                        int sum=0;
                        for(Voice voice:voices){
                            if(voice.index+1<voice.data.length){
                                int v=(short)((voice.data[voice.index]&255)|(voice.data[voice.index+1]<<8));
                                sum+=v;voice.index+=2;
                            }
                        }
                        short value=(short)Math.max(-32768,Math.min(32767,sum));
                        buffer[i]=(byte)value;buffer[i+1]=(byte)(value>>8);
                    }
                    voices.removeIf(v->v.index>=v.data.length);
                    line.write(buffer,0,buffer.length);
                }
            }catch(LineUnavailableException|IllegalArgumentException|SecurityException ex){unavailable=true;}
        }
    }

    static void test(String file)throws Exception{
        RiftFrontier game=new RiftFrontier(false);game.startGame();
        game.keys[KeyEvent.VK_W]=true;double old=game.pz;
        game.updateGame();if(game.pz<=old)throw new AssertionError("movement");
        game.keys[KeyEvent.VK_W]=false;
        Enemy enemy=game.enemies.get(0);
        Point p=game.project(new Vec(enemy.x,1.12,enemy.z));
        if(p==null)throw new AssertionError("projection");
        game.aimX=p.x;game.aimY=p.y;
        double oldHealth=enemy.hp;
        game.shoot();if(game.ammo!=23||enemy.hp>=oldHealth)throw new AssertionError("aim/shoot");
        game.reload();for(int i=0;i<75;i++)game.updateGame();
        if(game.ammo!=24)throw new AssertionError("reload");
        game.sound.effects.values().forEach(b->{if(b.length<100)throw new AssertionError("audio samples");});
        game.setSize(W,H);
        BufferedImage image=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();game.paint(g);g.dispose();
        if(file!=null)ImageIO.write(image,"png",new File(file));
        System.out.println("PASS: 3D projection, movement, aiming, shooting, reloading, sound generation and offscreen rendering.");
    }
    public static void main(String[] args)throws Exception{
        if(args.length>0&&args[0].equals("--test")){test(args.length>1?args[1]:null);return;}
        SwingUtilities.invokeLater(()->{
            JFrame window=new JFrame("Rift Frontier | 3D Survival");
            RiftFrontier game=new RiftFrontier(true);
            window.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            window.setResizable(false);window.add(game);window.pack();window.setLocationRelativeTo(null);
            window.setVisible(true);game.requestFocusInWindow();
        });
    }
}
