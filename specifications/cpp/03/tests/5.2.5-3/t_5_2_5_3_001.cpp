#include <cassert>

struct Point {
    int x;
};

int main() {
    Point point;
    Point* pointer = &point;
    pointer->x = 4;
    assert((*pointer).x == 4);
    return 0;
}
