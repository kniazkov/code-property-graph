#include <cassert>

template <typename T> struct Box {
    T v;
    T get() const { return v; }
};

int main() {
    Box<int> b;
    b.v = 8;
    assert(b.get() == 8);
    return 0;
}
