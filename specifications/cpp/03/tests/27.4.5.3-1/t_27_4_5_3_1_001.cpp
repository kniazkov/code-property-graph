#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::dec(os);
    return ((os.flags() & std::ios_base::basefield) == std::ios_base::dec) ? 0 : 1;
}
