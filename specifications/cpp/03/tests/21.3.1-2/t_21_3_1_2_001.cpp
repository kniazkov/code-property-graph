#include <cassert>
#include <string>

int main() {
    std::string s;
    assert(s.size() == 0);
    assert(s.data() != 0);
    return 0;
}
