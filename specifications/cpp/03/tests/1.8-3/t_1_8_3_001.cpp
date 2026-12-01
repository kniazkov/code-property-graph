#include <cassert>

struct Inner {
    int value;
};

struct Outer {
    Inner inner;
};

int main() {
    Outer outer;
    void* complete = static_cast<void*>(&outer);
    void* member = static_cast<void*>(&outer.inner);
    assert(complete == member);
    return 0;
}
