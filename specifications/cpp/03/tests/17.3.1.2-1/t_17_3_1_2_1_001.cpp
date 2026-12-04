#include <cassert>
#include <vector>

struct P {
    int x;
    P() : x(0) { }
};

int main() {
    std::vector<P> v(2);
    assert(v.size() == 2);
    return 0;
}
