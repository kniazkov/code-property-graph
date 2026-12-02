#include <cassert>

struct Point {
    int x;
};

int main() {
    Point p;
    p.x = 1;
    Point* ptr = &p;
    assert(ptr->x == 1);
    return 0;
}
