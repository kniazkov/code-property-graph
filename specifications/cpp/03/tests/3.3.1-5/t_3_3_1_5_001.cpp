#include <cassert>

class Shape;

namespace geom {
    void draw(class Local* p) { (void)p; }
    Local* make();
}

void inner() {
    class Temp* p = 0;
    (void)p;
}

int main() {
    Shape* s = 0;
    assert(s == 0);
    return 0;
}
