// Breath.java (파이어 불 뿜기, 아이스 입김 하나)

package server;

import common.Protocol;

// 앞쪽 부채꼴 공격 하나 (docs/game-design.md 4-2). 뿜는 플레이어를 따라다니고, 방향은 뿜기 시작할 때 정한 그대로다
// 피해는 게임 루프가 준다: 파이어는 뿜는 동안 Weapon.FLAME_HIT_EVERY틱마다, 아이스는 시작할 때 한 번
// 이 객체는 피해에 쓸 값과 화면에 보여 줄 남은 시간을 들고 있다. 게임 루프 스레드에서만 만들고 바꾼다
public class Breath {

	private final Player owner; // 뿜은 플레이어 (위치)
	private final int type; // Protocol.WEAPON_FLAME 또는 WEAPON_FREEZE
	private final int radius; // 닿는 거리(px)
	private final int fanHalf; // 부채꼴 반각(도)
	private final double dirX, dirY; // 뿜는 방향 (단위 벡터)
	private final int angle; // 뿜는 방향 (도, 0 = 오른쪽, 90 = 아래쪽)
	private final int damage; // 한 번 닿을 때 피해
	private final int burnDamage; // 파이어: 화상 피해
	private final int freezeTicks; // 아이스: 얼리는 시간
	private final int showTicks; // 보여 주는 시간 (파이어는 뿜는 시간)
	private int age = 0; // 뿜기 시작한 뒤 지난 틱

	public Breath(Player owner, Weapon w, double dirX, double dirY, int angle) {
		this.owner = owner;
		this.type = w.getType();
		this.radius = w.getRadius();
		this.fanHalf = w.getFanHalf();
		this.dirX = dirX;
		this.dirY = dirY;
		this.angle = angle;
		this.damage = w.getDamage();
		this.burnDamage = w.getBurnDamage();
		this.freezeTicks = w.getFreezeTicks();
		this.showTicks = (type == Protocol.WEAPON_FLAME) ? Weapon.FLAME_TICKS : Weapon.FREEZE_SHOW_TICKS;
	}

	public Player getOwner() {
		return owner;
	}

	public boolean isFlame() {
		return type == Protocol.WEAPON_FLAME;
	}

	public int getDamage() {
		return damage;
	}

	public int getBurnDamage() {
		return burnDamage;
	}

	public int getFreezeTicks() {
		return freezeTicks;
	}

	// 한 틱 지남. 다 보여 줬으면 true (목록에서 뺀다)
	public boolean tick() {
		return ++age >= showTicks;
	}

	// 이번 틱에 피해를 줄 차례인지. 파이어는 시작한 틱부터 FLAME_HIT_EVERY틱마다, 아이스는 시작한 틱에만
	public boolean isHitTick() {
		return isFlame() ? age % Weapon.FLAME_HIT_EVERY == 0 : age == 0;
	}

	// 몬스터 m이 부채꼴에 닿는지: 원끼리 닿고(중심 거리 < 거리 + 몬스터 반지름),
	// 몬스터 중심이 뿜는 방향의 좌우 fanHalf° 안
	public boolean covers(Monster m) {
		double dx = m.getX() - owner.getX(), dy = m.getY() - owner.getY();
		double dist = Math.sqrt(dx * dx + dy * dy);
		if (dist >= radius + m.getRadius()) {
			return false;
		}
		if (dist < 1) { // 바로 위에 있으면 맞는다
			return true;
		}
		double cos = (dx * dirX + dy * dirY) / dist; // 뿜는 방향과 몬스터 쪽 사이 각도의 cos
		return cos >= Math.cos(Math.toRadians(fanHalf));
	}

	// STATE의 W 항목: W,종류,x,y,거리,각도,폭 (폭: 부채꼴 전체 각도(도))
	public String toState() {
		String v = Protocol.SEP_VALUE;
		return Protocol.ITEM_WEAPON + v + type + v + Math.round(owner.getX()) + v + Math.round(owner.getY()) + v
				+ radius + v + angle + v + (fanHalf * 2);
	}
}
