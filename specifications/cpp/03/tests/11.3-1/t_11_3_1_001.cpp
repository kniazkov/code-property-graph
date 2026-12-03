#include <cassert>

class B {
protected:
    int x;
public:
    int y;
    B() : x(1), y(2) {}
};
class D : private B {
public:
    B::y;
    int getX() { return x; }
};

int main() {
    D d;
    assert(d.y == 2);
    assert(d.getX() == 1);
    return 0;
}
