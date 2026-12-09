#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::oct(os);
    return ((os.flags() & std::ios_base::basefield) == std::ios_base::oct) ? 0 : 1;
}
