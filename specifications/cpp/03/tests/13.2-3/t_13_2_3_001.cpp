#include <cassert>

class Buffer {
    int size;
public:
    Buffer(int s) : size(s) {}
    int get() const { return size; }
protected:
    Buffer(int s, int extra) : size(s + extra) {}
};
struct Derived : Buffer {
    Derived() : Buffer(1, 2) {}
    int value() { return get(); }
};

int main() {
    Derived d;
    assert(d.value() == 3);
    return 0;
}
