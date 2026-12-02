#include <cassert>

struct Point {
    int x;
    int y;
};

int main() {
    Point p;
    p.x = 1;
    Point* q = &p;
    q->y = 2;
    assert(p.x == 1);
    assert(p.y == 2);
    return 0;
}
