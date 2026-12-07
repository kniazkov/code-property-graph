#include <cassert>
#include <map>

int main() {
    std::map<int, int> m;
    assert(m[5] == 0);
    assert(m.size() == 1);
    return 0;
}
