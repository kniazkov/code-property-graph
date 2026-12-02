#include <cassert>

struct Point {
    int x;
};

int main() {
    Point point;
    point.x = 5;
    assert(point.x == 5);
    return 0;
}
