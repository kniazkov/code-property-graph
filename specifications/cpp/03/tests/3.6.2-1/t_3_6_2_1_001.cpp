#include <cassert>

struct Plain {
    int value;
};

Plain global = { 3 };

int main() {
    assert(global.value == 3);
    return 0;
}
