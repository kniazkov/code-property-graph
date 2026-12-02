#include <cassert>

extern "C" { int obj = 9; }

int main() {
    assert(obj == 9);
    return 0;
}
