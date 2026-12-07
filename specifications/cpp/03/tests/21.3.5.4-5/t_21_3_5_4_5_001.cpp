#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    std::string t("xxXYyy");
    std::string& r = s.insert(1, t, 2, 2);
    assert(&r == &s);
    assert(s == "aXYb");
    return 0;
}
