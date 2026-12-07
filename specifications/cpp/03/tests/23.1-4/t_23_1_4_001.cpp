#include <cassert>
#include <vector>

int main() {
    int t = 1;
    const int u = 2;
    int& r = (t = u);
    assert(t == 2);
    assert(&r == &t);
    return 0;
}
