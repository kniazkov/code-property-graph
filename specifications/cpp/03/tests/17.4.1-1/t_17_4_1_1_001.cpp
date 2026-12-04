#include <cassert>
#include <vector>
#include <string>

int main() {
    std::vector<int> v(2, 1);
    std::string s("abc");
    assert(v.size() == 2);
    assert(s.size() == 3);
    return 0;
}
