#include <cassert>

struct Shape {
    virtual int area() = 0;
    virtual ~Shape() {}
};
struct Square : Shape {
    int side;
    explicit Square(int s) : side(s) {}
    int area() { return side * side; }
};

int main() {
    Square s(3);
    Shape* p = &s;
    assert(p->area() == 9);
    return 0;
}
