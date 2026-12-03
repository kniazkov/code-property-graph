#include <cassert>

class E {
    int x;
public:
    class I {
    public:
        int y;
        void set(E* p, int i) { p->x = i; }
    };
    I make() { I i; i.y = 4; return i; }
    int read(I* p) { return p->y; }
};

int main() {
    E e;
    E::I i = e.make();
    assert(e.read(&i) == 4);
    return 0;
}
