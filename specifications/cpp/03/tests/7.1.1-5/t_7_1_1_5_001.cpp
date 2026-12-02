#include <cassert>

extern int g;
int g = 4;

int main() {
    assert(g == 4);
    return 0;
}
