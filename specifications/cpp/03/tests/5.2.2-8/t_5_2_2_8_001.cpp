#include <cassert>

int identity(int value) {
    return value;
}

int main() {
    assert(identity(1) + identity(2) == 3);
    return 0;
}
