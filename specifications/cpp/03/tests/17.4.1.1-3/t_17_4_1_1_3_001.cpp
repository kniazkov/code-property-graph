#include <cassert>
#include <vector>

int main() {
    ::std::vector<int> v(1, 4);
    assert(v[0] == 4);
    return 0;
}
