#include <cassert>
#include <vector>

int main() {
    std::vector<bool> v(1, false);
    std::vector<bool>::reference r = v[0];
    r = true;
    assert(v[0]);
    return 0;
}
