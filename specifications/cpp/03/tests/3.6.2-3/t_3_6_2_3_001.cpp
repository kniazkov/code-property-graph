#include <cassert>

struct Ready {
    int value;
    Ready() : value(2) { }
};

Ready global;

int main() {
    assert(global.value == 2);
    return 0;
}
