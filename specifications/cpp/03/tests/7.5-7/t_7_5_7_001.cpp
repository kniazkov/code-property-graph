#include <cassert>

extern "C" int i;
extern "C" { int i = 8; }

int main() {
    assert(i == 8);
    return 0;
}
