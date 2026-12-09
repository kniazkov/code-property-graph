#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::uppercase(os);
    return ((os.flags() & std::ios_base::uppercase) != 0) ? 0 : 1;
}
