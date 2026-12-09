int destroyed = 0;
int constructed = 0;
struct E { E() { if (constructed == 2) throw 1; ++constructed; } ~E() { ++destroyed; } };
int main() {
    try { E arr[4]; } catch (int) {}
    return (destroyed == 2) ? 0 : 1;
}
