#include <cassert>
#include <vector>

int main() {
    std::vector<bool> v(3, false);
    v[1] = true;
    assert(v.size() == 3);
    assert(v[1]);
    return 0;
}
