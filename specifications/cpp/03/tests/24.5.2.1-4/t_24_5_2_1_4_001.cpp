#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    {
        std::ostream_iterator<int> it(os);
        (void)it;
    }
    return 0;
}
