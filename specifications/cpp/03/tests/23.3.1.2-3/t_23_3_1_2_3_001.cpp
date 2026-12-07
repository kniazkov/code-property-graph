#include <cassert>
#include <map>

int main() {
    std::map<int, int> m;
    m[1] = 1;
    m[2] = 2;
    assert(m.size() == 2);
    return 0;
}
