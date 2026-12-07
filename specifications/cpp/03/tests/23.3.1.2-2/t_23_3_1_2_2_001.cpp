#include <cassert>
#include <map>

int main() {
    std::map<int, int> m;
    m[5] = 7;
    assert(m[5] == 7);
    return 0;
}
