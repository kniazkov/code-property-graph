#include <cassert>

struct Counter {
    int value;
    Counter() : value(0) { }
    void bump() { ++value; }
};

int main() {
    Counter c;
    c.bump();
    assert(c.value == 1);
    return 0;
}
