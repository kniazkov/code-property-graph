#include <cassert>
#include <string>

int main() {
    {
        std::string s("abc");
        assert(s.size() == 3);
    }
    assert(true);
    return 0;
}
