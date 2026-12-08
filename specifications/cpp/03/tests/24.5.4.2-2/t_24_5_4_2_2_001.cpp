#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostreambuf_iterator<char> it(os);
    std::ostreambuf_iterator<char>& ref = (it = 'r');
    assert(os.str() == "r");
    (void)ref;
    return 0;
}
