package local.footballroom.tv;

import java.util.*;

final class StationGroups {
    static List<List<TelevisionChannels.Station>> build(List<TelevisionChannels.Channel> channels,
            List<TelevisionChannels.Channel> internationalSeeds,List<TelevisionChannels.Channel> internationalUpdates,
            List<TelevisionChannels.Channel> importedChannels) {
        List<TelevisionChannels.Station> cctv = new ArrayList<>();
        List<TelevisionChannels.Station> satellite = new ArrayList<>();
        List<TelevisionChannels.Station> regional = new ArrayList<>();
        List<TelevisionChannels.Station> international = new ArrayList<>();
        List<TelevisionChannels.Channel> showcase = new ArrayList<>(internationalSeeds);
        showcase.addAll(internationalUpdates);
        international.addAll(TelevisionChannels.groupStations(showcase));
        for (TelevisionChannels.Station station : TelevisionChannels.groupStations(channels)) {
            if (station.key.startsWith("cctv-")) {
                cctv.add(station);
            } else if (station.name.endsWith("卫视")) {
                satellite.add(station);
            } else regional.add(station);
        }
        List<TelevisionChannels.Station> imported = TelevisionChannels.groupStations(importedChannels);
        return java.util.Arrays.asList(cctv, satellite, regional, international, imported);
    }
}
