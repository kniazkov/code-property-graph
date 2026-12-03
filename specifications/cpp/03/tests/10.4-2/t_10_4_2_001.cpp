#include <cassert>

struct Shape {
    virtual int area() = 0;
};
struct Rect : Shape {
    int w, h;
    Rect(int a, int b) : w(a), h(b) {}
    int area() { return w * h; }
};

int main() {
    Rect r(2, 5);
    Shape& s = r;
    assert(s.area() == 10);
    return 0;
}
