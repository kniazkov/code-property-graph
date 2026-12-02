#include <cassert>

int g = 5;
extern int h;
int h = 6;

int main() {
    assert(g == 5);
    assert(h == 6);
    return 0;
}
