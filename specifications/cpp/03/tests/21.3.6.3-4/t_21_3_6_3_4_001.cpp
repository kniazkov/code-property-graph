#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find_first_of("cb", 0, 2) == 1);
    return 0;
}
