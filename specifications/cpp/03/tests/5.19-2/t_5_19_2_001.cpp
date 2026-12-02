#include <cassert>

int g = 2 + 3;
int* gp = &g;

int main() {
    assert(g == 5);
    assert(*gp == 5);
    return 0;
}
