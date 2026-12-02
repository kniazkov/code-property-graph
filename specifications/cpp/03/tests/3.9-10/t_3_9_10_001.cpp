#include <cassert>

struct Plain {
    int value;
};

int main() {
    Plain p;
    p.value = 1;
    assert(p.value == 1);
    return 0;
}
