#include <sstream>

int main() {
    std::ostringstream a;
    std::ostream::sentry sa(a);
    std::ostringstream b;
    b.setstate(std::ios_base::failbit);
    std::ostream::sentry sb(b);
    return (static_cast<bool>(sa) && !static_cast<bool>(sb)) ? 0 : 1;
}
