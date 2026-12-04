#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(1, 5);
    assert(v[0] == 5);
    return 0;
}
