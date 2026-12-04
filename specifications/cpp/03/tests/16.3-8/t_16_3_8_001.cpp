#include <cassert>

#define A 1
#define B A

int main() {
    assert(B == 1);
    return 0;
}
