#include <cassert>

static int counter = 0;

int main() {
    extern int counter;
    assert(counter == 0);
    return 0;
}
