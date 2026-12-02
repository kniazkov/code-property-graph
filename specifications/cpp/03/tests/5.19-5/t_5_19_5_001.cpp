#include <cassert>

int g = 9;
int& gr = g;

int main() {
    assert(gr == 9);
    gr = 10;
    assert(g == 10);
    return 0;
}
