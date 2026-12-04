#include <cassert>
#include <limits>

int main() {
    bool t = std::numeric_limits<int>::traps;
    assert(t == true || t == false);
    return 0;
}
