#include <cassert>

int f(char*) { return 1; }

int main() {
    assert(f("x") == 1);
    return 0;
}
