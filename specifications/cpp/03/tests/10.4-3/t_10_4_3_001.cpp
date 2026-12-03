#include <cassert>

struct Shape {
    virtual int area() = 0;
};
struct Square : Shape {
    int area() { return 4; }
};

int main() {
    Square sq;
    Shape* p = &sq;
    Shape& r = sq;
    assert(p->area() == 4);
    assert(r.area() == 4);
    return 0;
}
